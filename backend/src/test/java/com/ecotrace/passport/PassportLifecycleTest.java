package com.ecotrace.passport;

import com.ecotrace.passport.domain.Passport;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PassportLifecycleTest {
    @Test void revokedTailDoesNotResurrectHistory(){
        UUID org=UUID.randomUUID(),period=UUID.randomUUID(),product=UUID.randomUUID();
        var a=new Passport(org,period,product,Map.of("schemaVersion",2),"a","sig","ET-AAAA-BBBB",Passport.Verification.SELF_DECLARED);
        var b=new Passport(org,period,product,Map.of("schemaVersion",3),"b","sig","ET-CCCC-DDDD",Passport.Verification.SELF_DECLARED);
        ReflectionTestUtils.setField(a,"id",UUID.randomUUID());ReflectionTestUtils.setField(b,"id",UUID.randomUUID());
        b.asVersion(2,a.getId());b.revoke("reason",UUID.randomUUID());
        var repo=mock(PassportRepository.class);
        when(repo.findAllByOrganizationIdAndPeriodIdAndProductIdOrderByVersionNumberAsc(org,period,product)).thenReturn(List.of(a,b));
        var service=new PassportLifecycleService(repo);
        assertThat(service.describe(a).status()).isEqualTo("SUPERSEDED");
        assertThat(service.describe(a).latestPublicCode()).isEqualTo("ET-CCCC-DDDD");
        assertThat(service.describe(b).status()).isEqualTo("REVOKED");
        a.revoke("old reason",UUID.randomUUID());
        assertThat(service.describe(a).status()).isEqualTo("REVOKED");
        assertThat(service.describe(a).replacementPublicCode()).isEqualTo("ET-CCCC-DDDD");
    }
}
