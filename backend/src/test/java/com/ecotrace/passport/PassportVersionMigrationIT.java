package com.ecotrace.passport;

import com.ecotrace.support.PostgresIntegrationTestSupport;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class PassportVersionMigrationIT extends PostgresIntegrationTestSupport {
    @org.springframework.beans.factory.annotation.Autowired javax.sql.DataSource original;
    @Test void legacyRowsAreOrderedWithoutChangingSignedContent(){
        String schema="migration_"+UUID.randomUUID().toString().replace("-","");
        var base=(com.zaxxer.hikari.HikariDataSource)original;
        var ds=new DriverManagerDataSource(base.getJdbcUrl()+(base.getJdbcUrl().contains("?")?"&":"?")+"currentSchema="+schema,base.getUsername(),base.getPassword());
        Flyway.configure().dataSource(ds).schemas(schema).defaultSchema(schema).target("16").load().migrate();
        var db=new JdbcTemplate(ds);
        UUID org=UUID.randomUUID(),facility=UUID.randomUUID(),period=UUID.randomUUID(),product=UUID.randomUUID();
        db.update("insert into organization(id,name) values(?,'Legacy')",org);
        db.update("insert into facility(id,organization_id,name) values(?,?,'Factory')",facility,org);
        db.update("insert into reporting_period(id,organization_id,facility_id,name,start_date,end_date) values(?,?,?,'2026','2026-01-01','2026-12-31')",period,org,facility);
        db.update("insert into product(id,organization_id,name) values(?,?,'Product')",product,org);
        UUID first=UUID.fromString("00000000-0000-0000-0000-000000000001"),second=UUID.fromString("00000000-0000-0000-0000-000000000002");
        for(UUID id:List.of(second,first))db.update("insert into passport(id,organization_id,period_id,product_id,payload,payload_hash,signature,public_code,issued_at) values(?,?,?,?,?::jsonb,?,?,?,'2026-12-13T00:00:00Z')",id,org,period,product,"{\"schemaVersion\":2}","a".repeat(64),"original-signature","ET-"+id.toString().substring(24));
        var before=db.queryForList("select id,payload,payload_hash,signature,key_id from passport order by id");
        Flyway.configure().dataSource(ds).schemas(schema).defaultSchema(schema).load().migrate();
        assertThat(db.queryForList("select id,payload,payload_hash,signature,key_id from passport order by id")).isEqualTo(before);
        assertThat(db.queryForList("select version_number from passport order by id",Integer.class)).containsExactly(1,2);
        assertThat(db.queryForObject("select previous_passport_id from passport where id=?",UUID.class,second)).isEqualTo(first);
        assertThatThrownBy(()->db.update("update passport set version_number=1,previous_passport_id=null where id=?",second)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
}
