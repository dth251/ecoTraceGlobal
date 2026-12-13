package com.ecotrace.auth;

import com.ecotrace.auth.dto.AuthDtos.*;
import com.ecotrace.auth.recovery.AccountMailSender;
import com.ecotrace.organization.repository.AppUserRepository;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class AccountMailIT extends PostgresIntegrationTestSupport {
    @Autowired MockMvc mvc;
    @Autowired AuthService auth;
    @Autowired AppUserRepository users;
    @MockitoBean AccountMailSender sender;
    String email; AuthResponse session;
    @BeforeEach void setup(){email="mail-"+UUID.randomUUID()+"@example.test";session=auth.register(new RegisterRequest("Mail test",null,"Owner",email,"Password123"));}
    @Test void forgotResponsesDoNotRevealWhetherEmailExists() throws Exception {
        var existing=mvc.perform(post("/auth/forgot-password").with(r->{r.setRemoteAddr("10.0.0.1");return r;}).contentType(MediaType.APPLICATION_JSON).content("{\"email\":\""+email+"\"}")).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        var missing=mvc.perform(post("/auth/forgot-password").with(r->{r.setRemoteAddr("10.0.0.2");return r;}).contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"absent@example.test\"}")).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        assertThat(existing).isEqualTo(missing).doesNotContain("token",email);
    }
    @Test void resendAndStatusRequireLogin() throws Exception {
        mvc.perform(post("/auth/resend-verification")).andExpect(status().isUnauthorized());
        mvc.perform(get("/auth/email-verification")).andExpect(status().isUnauthorized());
        mvc.perform(get("/auth/email-verification").header("Authorization","Bearer "+session.accessToken())).andExpect(status().isOk());
    }
    @Test void verificationRequiresExplicitPostAndOnlyWorksOnce() throws Exception {
        AtomicReference<String> raw=new AtomicReference<>();doAnswer(call->{raw.set(call.getArgument(1));return null;}).when(sender).sendVerification(eq(email),anyString());
        mvc.perform(post("/auth/resend-verification").with(r->{r.setRemoteAddr(UUID.randomUUID().toString());return r;}).header("Authorization","Bearer "+session.accessToken())).andExpect(status().isAccepted());
        assertThat(raw.get()).isNotBlank();
        mvc.perform(get("/auth/verify-email").param("token",raw.get())).andExpect(status().isMethodNotAllowed());
        assertThat(users.findByEmail(email).orElseThrow().getEmailVerifiedAt()).isNull();
        String body="{\"token\":\""+raw.get()+"\"}";
        mvc.perform(post("/auth/verify-email").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNoContent());
        assertThat(users.findByEmail(email).orElseThrow().getEmailVerifiedAt()).isNotNull();
        mvc.perform(post("/auth/verify-email").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
    }
    @Test void mailFailureDoesNotVerifyAndRateLimitIsGeneric() throws Exception {
        doThrow(new IllegalStateException("SMTP unavailable")).when(sender).sendVerification(anyString(),anyString());
        String ip=UUID.randomUUID().toString();
        mvc.perform(post("/auth/resend-verification").with(r->{r.setRemoteAddr(ip);return r;}).header("Authorization","Bearer "+session.accessToken())).andExpect(status().isAccepted());
        assertThat(users.findByEmail(email).orElseThrow().getEmailVerifiedAt()).isNull();
        mvc.perform(post("/auth/resend-verification").with(r->{r.setRemoteAddr(ip);return r;}).header("Authorization","Bearer "+session.accessToken())).andExpect(status().isTooManyRequests());
    }
}
