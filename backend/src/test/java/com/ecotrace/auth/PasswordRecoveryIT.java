package com.ecotrace.auth;

import com.ecotrace.auth.dto.AuthDtos.*;
import com.ecotrace.auth.recovery.AccountRecoveryService;
import com.ecotrace.auth.recovery.AccountToken.Purpose;
import com.ecotrace.auth.recovery.AccountTokenService;
import com.ecotrace.organization.repository.AppUserRepository;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

class PasswordRecoveryIT extends PostgresIntegrationTestSupport {
    @Autowired AuthService auth;
    @Autowired AccountRecoveryService recovery;
    @Autowired AccountTokenService tokens;
    @Autowired JwtService jwt;
    @Autowired AppUserRepository users;
    @Test void resetRejectsOldAccessAndRefreshButAllowsNewLogin(){
        String email="reset-"+UUID.randomUUID()+"@example.test";
        var session=auth.register(new RegisterRequest("Test",null,"Owner",email,"Password123"));
        UUID id=UUID.fromString(session.user().id());String token=tokens.issue(id,Purpose.RESET_PASSWORD);
        assertThat(jwt.parseAccessToken(session.accessToken()).userId()).isEqualTo(id);
        recovery.resetPassword(token,"NewPassword123");
        assertThatThrownBy(()->jwt.parseAccessToken(session.accessToken())).hasMessageContaining("token");
        assertThatThrownBy(()->auth.refresh(new RefreshRequest(session.refreshToken()))).hasMessageContaining("token");
        assertThatThrownBy(()->auth.login(new LoginRequest(email,"Password123"))).isInstanceOf(com.ecotrace.common.exception.ApiException.class).extracting("code").isEqualTo("INVALID_CREDENTIALS");
        var newSession=auth.login(new LoginRequest(email,"NewPassword123"));
        assertThat(jwt.parseAccessToken(newSession.accessToken()).userId()).isEqualTo(id);
        assertThatThrownBy(()->recovery.resetPassword(token,"AgainPassword123")).hasMessageContaining("link");
    }
    @Test void invalidPasswordDoesNotConsumeToken(){
        var session=auth.register(new RegisterRequest("Test",null,"Owner","policy-"+UUID.randomUUID()+"@example.test","Password123"));
        var token=tokens.issue(UUID.fromString(session.user().id()),Purpose.RESET_PASSWORD);
        for(String bad:new String[]{"short1","abcdefgh","12345678","a1".repeat(37)})assertThatThrownBy(()->recovery.resetPassword(token,bad)).isInstanceOf(RuntimeException.class);
        recovery.resetPassword(token,"ValidPassword123");
        assertThat(users.findById(UUID.fromString(session.user().id())).orElseThrow().getCredentialVersion()).isEqualTo(1);
    }
}
