package com.ecotrace.auth.recovery;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service
public class AccountRequestLimiter {
    private final JdbcTemplate jdbc;
    public AccountRequestLimiter(JdbcTemplate jdbc){this.jdbc=jdbc;}
    @Transactional
    public boolean acquire(String email,String ip,Instant now){
        now=now.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        var keys=List.of(AccountTokenService.hash("email:"+email.trim().toLowerCase(Locale.ROOT)),AccountTokenService.hash("ip:"+ip)).stream().sorted().toList();
        boolean allowed=true;
        for(String key:keys){
            jdbc.update("insert into account_request_limit(key_hash,window_start,last_request,request_count) values(?,?,?,0) on conflict do nothing",key,Timestamp.from(now),Timestamp.from(now.minusSeconds(60)));
            var row=jdbc.queryForMap("select * from account_request_limit where key_hash=? for update",key);
            Instant start=((Timestamp)row.get("window_start")).toInstant(),last=((Timestamp)row.get("last_request")).toInstant();
            int count=((Number)row.get("request_count")).intValue();
            if(now.isBefore(last.plusSeconds(60))||now.isBefore(start.plusSeconds(900))&&count>=5)allowed=false;
        }
        if(allowed)for(String key:keys)jdbc.update("update account_request_limit set request_count=case when window_start<=? then 1 else request_count+1 end, window_start=case when window_start<=? then ? else window_start end,last_request=? where key_hash=?",Timestamp.from(now.minusSeconds(900)),Timestamp.from(now.minusSeconds(900)),Timestamp.from(now),Timestamp.from(now),key);
        return allowed;
    }
    @Transactional
    public void cleanup(){jdbc.update("delete from account_request_limit where last_request < current_timestamp - interval '1 day'");}
}
