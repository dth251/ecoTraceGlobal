package com.ecotrace.auth.recovery;

import com.ecotrace.common.audit.AuditService;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.organization.repository.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class AccountEmailService {
    private static final Logger LOG=LoggerFactory.getLogger(AccountEmailService.class);
    private final AppUserRepository users;
    private final AccountTokenService tokens;
    private final AccountRequestLimiter limiter;
    private final AccountMailSender mail;
    private final AuditService audit;
    public AccountEmailService(AppUserRepository users,AccountTokenService tokens,AccountRequestLimiter limiter,AccountMailSender mail,AuditService audit){this.users=users;this.tokens=tokens;this.limiter=limiter;this.mail=mail;this.audit=audit;}
    public void forgotPassword(String email,String ip){
        String normalized=email.trim().toLowerCase(Locale.ROOT);limit(normalized,ip);
        users.findByEmail(normalized).filter(u->u.isActive()).ifPresent(u->deliver(u.getId(),u.getEmail(),AccountToken.Purpose.RESET_PASSWORD));
    }
    public void resend(UUID userId,String ip){
        var user=users.findById(userId).filter(u->u.isActive()).orElseThrow(()->new ApiException(HttpStatus.UNAUTHORIZED,"UNAUTHORIZED","Not authenticated"));
        limit(user.getEmail(),ip);
        if(user.getEmailVerifiedAt()==null)deliver(userId,user.getEmail(),AccountToken.Purpose.VERIFY_EMAIL);
    }
    public void initialVerification(UUID userId){try{resend(userId,"initial:"+userId);}catch(RuntimeException error){LOG.warn("Initial account email unavailable; account registration remains complete");}}
    public void verify(String raw){tokens.consume(raw,AccountToken.Purpose.VERIFY_EMAIL,user->{user.verifyEmail(Instant.now());audit.record(user.getOrganization().getId(),user.getId(),AuditService.UPDATE,"account_email",user.getId(),null,Map.of("emailVerified",true));});}
    private void limit(String email,String ip){if(!limiter.acquire(email,ip,Instant.now()))throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,"ACCOUNT_RATE_LIMITED","Please wait before requesting another account email");}
    private void deliver(UUID user,String email,AccountToken.Purpose purpose){
        String token=tokens.issue(user,purpose);
        try{if(purpose==AccountToken.Purpose.RESET_PASSWORD)mail.sendReset(email,token);else mail.sendVerification(email,token);}
        catch(RuntimeException error){LOG.warn("Account email delivery unavailable; retry after cooldown");}
    }
}
