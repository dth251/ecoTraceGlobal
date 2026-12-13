package com.ecotrace.auth.recovery;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AccountTokenRepository {
    private final JdbcTemplate jdbc;
    public AccountTokenRepository(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public Optional<AccountToken> find(String hash){
        return jdbc.query("select * from account_token where token_hash=?",(r,n)->new AccountToken(r.getString("token_hash").trim(),r.getObject("user_id",UUID.class),AccountToken.Purpose.valueOf(r.getString("purpose")),r.getTimestamp("expires_at").toInstant(),r.getTimestamp("consumed_at")==null?null:r.getTimestamp("consumed_at").toInstant()),hash).stream().findFirst();
    }
    public void replace(UUID user,AccountToken.Purpose purpose,String hash,Instant now,Instant expires){
        jdbc.update("update account_token set consumed_at=? where user_id=? and purpose=? and consumed_at is null",Timestamp.from(now),user,purpose.name());
        jdbc.update("insert into account_token(token_hash,user_id,purpose,created_at,expires_at) values(?,?,?,?,?)",hash,user,purpose.name(),Timestamp.from(now),Timestamp.from(expires));
    }
    public void consumed(String hash,Instant now){jdbc.update("update account_token set consumed_at=? where token_hash=?",Timestamp.from(now),hash);}
    public void cleanup(){jdbc.update("delete from account_token where expires_at < current_timestamp - interval '7 days'");}
}
