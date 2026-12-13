package com.ecotrace.passport;

import com.ecotrace.auth.AuthService;
import com.ecotrace.auth.dto.AuthDtos.LoginRequest;
import com.ecotrace.common.tenant.TenantContext;
import com.ecotrace.support.TestTenant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class PassportVersionVerificationIT extends PassportMerkleIssuanceIT {
    @Autowired MockMvc mvc;
    @Autowired AuthService authentication;
    @Test void historicalQrAndProofStayPublicAndNeverExposeInternalReason() throws Exception {
        var a=service.issue(periodId,productId);var b=service.replace(a.id(),"Internal replacement reason");
        service.revoke(b.id(),"Internal revocation reason");TestTenant.logout();
        mvc.perform(get("/public/verify/"+a.publicCode())).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                .andExpect(jsonPath("$.status").value("SUPERSEDED")).andExpect(jsonPath("$.signatureValid").value(true))
                .andExpect(jsonPath("$.latestPublicCode").value(b.publicCode())).andExpect(jsonPath("$.reason").doesNotExist()).andExpect(jsonPath("$.revokedBy").doesNotExist());
        mvc.perform(get("/public/verify/"+a.publicCode()+"/proof").param("sha256","01".repeat(32))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUPERSEDED"));
        mvc.perform(get("/public/verify/"+b.publicCode())).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVOKED")).andExpect(jsonPath("$.signatureValid").value(true));
    }
    @Test void editorViewerAndSystemAdminCannotReplaceOrRevoke() throws Exception {
        var root=service.issue(periodId,productId);var owner=TenantContext.principal();
        for(String role:new String[]{"EDITOR","VIEWER","SYSTEM_ADMIN"}){
            jdbc.update("update app_user set role=? where id=?",role,owner.userId());
            var session=authentication.login(new LoginRequest(owner.email(),"Pass1234"));TestTenant.logout();
            for(String action:new String[]{"replace","revoke"})mvc.perform(post("/passports/"+root.id()+"/"+action).header("Authorization","Bearer "+session.accessToken()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Forbidden action\"}")).andExpect(status().isForbidden());
        }
    }
    @Test void anotherTenantCannotReplaceOrRevoke() throws Exception {
        var root=service.issue(periodId,productId);var other=TestTenant.registerAndLogin(auth,"Other tenant");
        var session=authentication.login(new LoginRequest(other.email(),"Pass1234"));TestTenant.logout();
        for(String action:new String[]{"replace","revoke"})mvc.perform(post("/passports/"+root.id()+"/"+action).header("Authorization","Bearer "+session.accessToken()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Foreign action\"}")).andExpect(status().isNotFound());
    }
}
