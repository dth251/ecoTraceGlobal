package com.ecotrace.auth.recovery;

import com.ecotrace.common.audit.AuditService;
import com.ecotrace.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import java.util.Map;

@Service
public class AccountRecoveryService {
    private final AccountTokenService tokens;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    public AccountRecoveryService(AccountTokenService tokens,PasswordEncoder encoder,AuditService audit){this.tokens=tokens;this.encoder=encoder;this.audit=audit;}
    public void resetPassword(String token,String password){
        if(password==null||password.length()<8||password.length()>72||!password.matches("(?s)^(?=.*[A-Za-z])(?=.*\\d).+$"))throw new ApiException(HttpStatus.BAD_REQUEST,"PASSWORD_WEAK","Password must have 8–72 characters, including a letter and digit");
        // BCrypt expensive work happens before acquiring the account lock.
        String encoded=encoder.encode(password);
        tokens.consume(token,AccountToken.Purpose.RESET_PASSWORD,user->{
            user.resetPassword(encoded);
            audit.record(user.getOrganization().getId(),user.getId(),AuditService.UPDATE,"account_credentials",user.getId(),null,Map.of("passwordReset",true));
        });
    }
}
