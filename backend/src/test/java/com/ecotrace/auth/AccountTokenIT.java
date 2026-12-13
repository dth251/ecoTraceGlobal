package com.ecotrace.auth;

import com.ecotrace.auth.recovery.AccountToken.Purpose;
import com.ecotrace.auth.recovery.AccountTokenService;
import com.ecotrace.auth.recovery.AccountRequestLimiter;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import com.ecotrace.support.TestTenant;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.*;

class AccountTokenIT extends PostgresIntegrationTestSupport {
    @Autowired AuthController auth;
    @Autowired AccountTokenService tokens;
    @Autowired AccountRequestLimiter limiter;
    @Autowired JdbcTemplate jdbc;
    UUID user;
    @BeforeEach void setup(){ var response=TestTenant.registerAndLogin(auth,"Recovery "+UUID.randomUUID()); user=response.userId(); }
    @AfterEach void cleanup(){TestTenant.logout();}
    @Test void onlyHashStoredAndPurposesHaveDifferentTtls(){
        String reset=tokens.issue(user,Purpose.RESET_PASSWORD);
        String verify=tokens.issue(user,Purpose.VERIFY_EMAIL);
        var rows=jdbc.queryForList("select token_hash, expires_at, created_at from account_token where user_id=? and consumed_at is null order by created_at",user);
        assertThat(rows).hasSize(2);
        assertThat(rows.toString()).doesNotContain(reset,verify);
        Long resetMinutes=jdbc.queryForObject("select extract(epoch from expires_at-created_at)::bigint/60 from account_token where user_id=? and purpose='RESET_PASSWORD' and consumed_at is null",Long.class,user);
        Long verifyMinutes=jdbc.queryForObject("select extract(epoch from expires_at-created_at)::bigint/60 from account_token where user_id=? and purpose='VERIFY_EMAIL' and consumed_at is null",Long.class,user);
        assertThat(resetMinutes).isEqualTo(30);assertThat(verifyMinutes).isEqualTo(1440);
    }
    @Test void wrongPurposeExpiredAndResentTokensAreRejected(){
        String old=tokens.issue(user,Purpose.RESET_PASSWORD);
        assertThatThrownBy(()->tokens.consume(old,Purpose.VERIFY_EMAIL,u->{})).isInstanceOf(ApiException.class);
        String current=tokens.issue(user,Purpose.RESET_PASSWORD);
        assertThatThrownBy(()->tokens.consume(old,Purpose.RESET_PASSWORD,u->{})).isInstanceOf(ApiException.class);
        jdbc.update("update account_token set expires_at=current_timestamp where user_id=?",user);
        assertThatThrownBy(()->tokens.consume(current,Purpose.RESET_PASSWORD,u->{})).isInstanceOf(ApiException.class);
    }
    @Test void failedActionDoesNotConsumeToken(){
        String raw=tokens.issue(user,Purpose.RESET_PASSWORD);
        assertThatThrownBy(()->tokens.consume(raw,Purpose.RESET_PASSWORD,u->{throw new IllegalStateException("rollback");})).isInstanceOf(IllegalStateException.class);
        tokens.consume(raw,Purpose.RESET_PASSWORD,u->{});
        assertThatThrownBy(()->tokens.consume(raw,Purpose.RESET_PASSWORD,u->{})).isInstanceOf(ApiException.class);
    }
    @Test void twoConcurrentConsumersOnlyOneCommits() throws Exception {
        String raw=tokens.issue(user,Purpose.RESET_PASSWORD);
        AtomicInteger actions=new AtomicInteger(); CountDownLatch start=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)){
            Callable<Boolean> call=()->{start.await();try{tokens.consume(raw,Purpose.RESET_PASSWORD,u->actions.incrementAndGet());return true;}catch(ApiException e){return false;}};
            var a=pool.submit(call);var b=pool.submit(call);start.countDown();assertThat(List.of(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
        }assertThat(actions).hasValue(1);
    }
    @Test void limitsPersistAcrossServiceInstancesAndWindows(){
        String email=UUID.randomUUID()+"@example.test",ip=UUID.randomUUID().toString();Instant now=Instant.parse("2026-12-13T00:00:00.123456789Z");
        assertThat(limiter.acquire(email,ip,now)).isTrue();assertThat(limiter.acquire(email,ip,now.plusSeconds(59))).isFalse();
        for(int i=1;i<5;i++)assertThat(limiter.acquire(email,ip,now.plusSeconds(i*60))).isTrue();
        assertThat(limiter.acquire(email,ip,now.plusSeconds(300))).isFalse();
        assertThat(limiter.acquire(email,ip,now.plusSeconds(900))).isTrue();
        assertThat(limiter.acquire("different@example.test",ip,now.plusSeconds(901))).isFalse();
        assertThat(limiter.acquire(email,"other-ip",now.plusSeconds(901))).isFalse();
    }
}
