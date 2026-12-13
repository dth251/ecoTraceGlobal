package com.ecotrace.passport;

import com.ecotrace.common.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

class PassportVersionIssuanceIT extends PassportMerkleIssuanceIT {
    @Autowired MerkleProofService proofs;
    @Test void versionsKeepTheirOwnSnapshotsAndNeverResurrect(){
        var a=service.issue(periodId,productId);
        var original=passports.findById(a.id()).orElseThrow();var payload=original.getPayload();String signature=original.getSignature();
        var oldTree=snapshots.findByPassportId(a.id()).orElseThrow().getTree();
        var b=service.replace(a.id(),"Update publication");
        assertThat(b.versionNumber()).isEqualTo(2);
        assertThat(service.verifyPublicCode(a.publicCode())).containsEntry("status","SUPERSEDED").containsEntry("latestPublicCode",b.publicCode());
        assertThatThrownBy(()->service.replace(a.id(),"duplicate")).isInstanceOf(ApiException.class);
        service.revoke(b.id(),"Internal reason");service.revoke(b.id(),"Must not replace reason");
        assertThat(passports.findById(b.id()).orElseThrow().getRevocationReason()).isEqualTo("Internal reason");
        assertThat(service.verifyPublicCode(a.publicCode()).get("status")).isEqualTo("SUPERSEDED");
        assertThat(service.verifyPublicCode(b.publicCode())).containsEntry("status","REVOKED").containsEntry("signatureValid",true).doesNotContainKeys("revocationReason","revokedBy","reason");
        var c=service.replace(b.id(),"New valid version");
        assertThat(c.versionNumber()).isEqualTo(3);
        assertThat(service.verifyPublicCode(a.publicCode()).get("latestPublicCode")).isEqualTo(c.publicCode());
        assertThat(passports.findById(a.id()).orElseThrow().getPayload()).isEqualTo(payload);
        assertThat(passports.findById(a.id()).orElseThrow().getSignature()).isEqualTo(signature);
        assertThat(snapshots.findByPassportId(a.id()).orElseThrow().getTree()).isEqualTo(oldTree);
        assertThat(proofs.proof(a.publicCode(),"01".repeat(32)).status()).isEqualTo("SUPERSEDED");
        assertThat(proofs.proof(a.publicCode(),"01".repeat(32)).root()).isEqualTo(oldTree.root());
        assertThat(jdbc.queryForObject("select count(*) from audit_log where entity='passport' and entity_id=? and action='REVOKE_PASSPORT'",Long.class,b.id().toString())).isEqualTo(1);
    }
    @Test void concurrentIssueAndReplaceDoNotFork() throws Exception {
        var roots=race(()->service.issue(periodId,productId));
        assertThat(roots).hasSize(1);
        var children=race(()->service.replace(roots.getFirst().id(),"Concurrent update"));
        assertThat(children).hasSize(1);
        assertThat(passports.findAllByOrganizationIdAndPeriodIdAndProductIdOrderByVersionNumberAsc(orgId,periodId,productId)).hasSize(2);
    }
    @Test void replacementFailureDoesNotSupersedeOldVersion(){
        var root=service.issue(periodId,productId);
        jdbc.execute("ALTER TABLE passport_merkle_snapshot ADD CONSTRAINT test_replacement_fail CHECK (false) NOT VALID");
        try{assertThatThrownBy(()->service.replace(root.id(),"Broken update")).isInstanceOf(RuntimeException.class);}
        finally{jdbc.execute("ALTER TABLE passport_merkle_snapshot DROP CONSTRAINT test_replacement_fail");}
        assertThat(service.verifyPublicCode(root.publicCode()).get("status")).isEqualTo("VALID");
        assertThat(passports.findAllByOrganizationIdAndPeriodIdAndProductIdOrderByVersionNumberAsc(orgId,periodId,productId)).hasSize(1);
    }
    @Test void schemaThreeStillBindsPublicCode(){
        var issued=service.issue(periodId,productId);var p=passports.findById(issued.id()).orElseThrow();
        assertThat(signing.verifyPayload(p.getPayload(),p.getPayloadHash(),p.getSignature(),p.getKeyId(),"ET-WRONG-CODE")).isFalse();
        var unknown=new LinkedHashMap<String,Object>(p.getPayload());unknown.put("schemaVersion",99);
        var canonical=SigningService.canonicalJson(unknown);var signed=signing.signWithKeyId(canonical);
        assertThat(signing.verifyPayload(unknown,signing.sha256Hex(canonical),signed.signatureBase64(),signed.keyId(),p.getPublicCode())).isFalse();
    }
    private List<PassportService.PassportView> race(Callable<PassportService.PassportView> action) throws Exception {
        var authentication=SecurityContextHolder.getContext().getAuthentication();CountDownLatch start=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)){
            Callable<PassportService.PassportView> worker=()->{SecurityContextHolder.getContext().setAuthentication(authentication);try{start.await();return action.call();}catch(ApiException conflict){assertThat(conflict.getStatus().value()).isEqualTo(409);return null;}finally{SecurityContextHolder.clearContext();}};
            var a=pool.submit(worker);var b=pool.submit(worker);start.countDown();
            return java.util.stream.Stream.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS)).filter(Objects::nonNull).toList();
        }
    }
}
