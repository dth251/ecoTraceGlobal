package com.ecotrace.support;

import com.ecotrace.auth.AuthController;
import com.ecotrace.auth.AuthPrincipal;
import com.ecotrace.auth.dto.AuthDtos.AuthResponse;
import com.ecotrace.auth.dto.AuthDtos.RegisterRequest;
import com.ecotrace.organization.domain.Role;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.UUID;

/** Tạo một doanh nghiệp mới và đăng nhập giả lập (đặt principal vào SecurityContext) cho integration test. */
public final class TestTenant {

    private TestTenant() {
    }

    public static AuthPrincipal registerAndLogin(AuthController auth, String companyName) {
        String email = "owner-" + UUID.randomUUID() + "@test.vn";
        AuthResponse res = auth.register(new RegisterRequest(companyName, null, "Owner", email, "Pass1234"));
        AuthPrincipal principal = new AuthPrincipal(UUID.fromString(res.user().id()),
                UUID.fromString(res.user().organizationId()), email, Role.OWNER);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal, null,
                List.of(new SimpleGrantedAuthority("ROLE_OWNER"))));
        return principal;
    }

    public static void logout() {
        SecurityContextHolder.clearContext();
    }
}
