package com.ecotrace.auth.recovery;

import com.ecotrace.common.exception.ApiException;
import com.ecotrace.organization.domain.AppUser;
import com.ecotrace.organization.repository.AppUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Consumer;

@Service
public class AccountTokenService {
    private final AppUserRepository users;
    private final AccountTokenRepository tokens;
    private final Duration resetTtl,verifyTtl;
    private final SecureRandom random=new SecureRandom();
    public AccountTokenService(AppUserRepository users,AccountTokenRepository tokens,
            @Value("${app.account-mail.reset-ttl:PT30M}") Duration resetTtl,
            @Value("${app.account-mail.verify-ttl:PT24H}") Duration verifyTtl){this.users=users;this.tokens=tokens;this.resetTtl=resetTtl;this.verifyTtl=verifyTtl;}
    @Transactional
    public String issue(UUID userId,AccountToken.Purpose purpose){
        users.lockById(userId).filter(AppUser::isActive).orElseThrow(AccountTokenService::invalid);
        byte[] bytes=new byte[32];random.nextBytes(bytes);String raw=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now=Instant.now();tokens.replace(userId,purpose,hash(raw),now,now.plus(purpose==AccountToken.Purpose.RESET_PASSWORD?resetTtl:verifyTtl));return raw;
    }
    @Transactional
    public void consume(String raw,AccountToken.Purpose purpose,Consumer<AppUser> action){
        if(raw==null||raw.length()>256)throw invalid();
        String hash=hash(raw);
        AccountToken candidate=tokens.find(hash).orElseThrow(AccountTokenService::invalid);
        AppUser user=users.lockById(candidate.userId()).filter(AppUser::isActive).orElseThrow(AccountTokenService::invalid);
        // All issue/consume operations lock the same user before rereading token state.
        AccountToken token=tokens.find(hash).orElseThrow(AccountTokenService::invalid);
        Instant now=Instant.now();
        if(token.purpose()!=purpose||token.consumedAt()!=null||!now.isBefore(token.expiresAt()))throw invalid();
        action.accept(user);tokens.consumed(hash,now);
    }
    public static String hash(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    private static ApiException invalid(){return new ApiException(HttpStatus.BAD_REQUEST,"ACCOUNT_TOKEN_INVALID","Invalid or expired account link");}
}
