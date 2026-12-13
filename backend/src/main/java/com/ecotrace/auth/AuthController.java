package com.ecotrace.auth;

import com.ecotrace.auth.dto.AuthDtos.AuthResponse;
import com.ecotrace.auth.dto.AuthDtos.LoginRequest;
import com.ecotrace.auth.dto.AuthDtos.RefreshRequest;
import com.ecotrace.auth.dto.AuthDtos.RegisterRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth")
@RestController
@RequestMapping("/auth")
public class AuthController {

    private final com.ecotrace.auth.recovery.AccountEmailService emails;
    private final AuthService authService;
    private final com.ecotrace.auth.recovery.AccountRecoveryService recovery;

    public AuthController(AuthService authService, com.ecotrace.auth.recovery.AccountRecoveryService recovery, com.ecotrace.auth.recovery.AccountEmailService emails) {
        this.emails=emails;
        this.authService = authService;
        this.recovery = recovery;
    }

    public record ResetPasswordRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=256) String token,
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(min=8,max=72) String password) {}

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest req){recovery.resetPassword(req.token(),req.password());}

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest req) {
        AuthResponse response=authService.register(req);
        emails.initialVerification(java.util.UUID.fromString(response.user().id()));
        return response;
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req) {
        return authService.login(req);
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest req) {
        return authService.refresh(req);
    }
}

