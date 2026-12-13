package com.ecotrace.auth.recovery;

import com.ecotrace.common.tenant.TenantContext;
import com.ecotrace.organization.repository.AppUserRepository;
import com.ecotrace.common.exception.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;

@RestController
@RequestMapping("/auth")
public class EmailVerificationController {
    private final AccountEmailService service;
    private final AppUserRepository users;
    public EmailVerificationController(AccountEmailService service,AppUserRepository users){this.service=service;this.users=users;}
    public record EmailRequest(@NotBlank @Email @Size(max=255) String email){}
    public record TokenRequest(@NotBlank @Size(max=256) String token){}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record Status(Instant emailVerifiedAt){}
    @PostMapping("/forgot-password") @ResponseStatus(HttpStatus.ACCEPTED)
    public void forgot(@Valid @RequestBody EmailRequest req,HttpServletRequest request){service.forgotPassword(req.email(),request.getRemoteAddr());}
    @PostMapping("/resend-verification") @ResponseStatus(HttpStatus.ACCEPTED) @PreAuthorize("isAuthenticated()")
    public void resend(HttpServletRequest request){service.resend(TenantContext.userId(),request.getRemoteAddr());}
    @PostMapping("/verify-email") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verify(@Valid @RequestBody TokenRequest req){service.verify(req.token());}
    @GetMapping("/email-verification") @PreAuthorize("isAuthenticated()")
    public Status status(){return new Status(users.findById(TenantContext.userId()).orElseThrow(()->new ApiException(HttpStatus.UNAUTHORIZED,"UNAUTHORIZED","Not authenticated")).getEmailVerifiedAt());}
}
