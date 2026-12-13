package com.ecotrace.auth.recovery;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
public class AccountMaintenance {
    private final AccountTokenRepository tokens;
    private final AccountRequestLimiter limits;
    public AccountMaintenance(AccountTokenRepository tokens,AccountRequestLimiter limits){this.tokens=tokens;this.limits=limits;}
    @Scheduled(fixedDelay=3600000,initialDelay=3600000)
    public void cleanup(){tokens.cleanup();limits.cleanup();}
}
