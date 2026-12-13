package com.ecotrace.auth;

import com.ecotrace.organization.domain.AppUser;
import com.ecotrace.organization.domain.Organization;
import com.ecotrace.organization.domain.Role;
import com.ecotrace.organization.repository.AppUserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CredentialVersionTest {
    @Test void legacyTokensWorkOnlyUntilFirstReset(){
        var props=new JwtProperties("test-secret-at-least-32-characters-long",Duration.ofMinutes(30),Duration.ofDays(14));
        var users=mock(AppUserRepository.class);UUID id=UUID.randomUUID(),org=UUID.randomUUID();
        var user=new AppUser(new Organization("Test",null),"a@example.test","hash","Owner",Role.OWNER);
        when(users.findById(id)).thenReturn(Optional.of(user));
        var jwt=new JwtService(props,users);
        var token=Jwts.builder().subject(id.toString()).claim("org",org.toString()).claim("role","OWNER").claim("email","a@example.test").claim("typ","access").expiration(new Date(System.currentTimeMillis()+60000)).signWith(Keys.hmacShaKeyFor(props.secret().getBytes(StandardCharsets.UTF_8))).compact();
        assertThat(jwt.parseAccessToken(token).userId()).isEqualTo(id);
        user.resetPassword("new-hash");
        assertThatThrownBy(()->jwt.parseAccessToken(token)).hasMessageContaining("token");
    }
}
