package com.ecotrace.passport;

import com.ecotrace.ai.AiServiceClient;
import com.ecotrace.ai.dto.AiDtos.PassportReadinessResponse;
import com.ecotrace.auth.AuthController;
import com.ecotrace.document.DocumentRepository;
import com.ecotrace.document.domain.Document;
import com.ecotrace.organization.domain.Facility;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.repository.FacilityRepository;
import com.ecotrace.organization.repository.ReportingPeriodRepository;
import com.ecotrace.passport.domain.Passport;
import com.ecotrace.product.ProductFootprintRepository;
import com.ecotrace.product.ProductRepository;
import com.ecotrace.product.domain.Product;
import com.ecotrace.product.domain.ProductFootprint;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import com.ecotrace.support.TestTenant;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class PassportMerkleIssuanceIT extends PostgresIntegrationTestSupport {
    @Autowired AuthController auth;
    @Autowired PassportService service;
    @Autowired PassportRepository passports;
    @Autowired PassportMerkleSnapshotRepository snapshots;
    @Autowired DocumentRepository documents;
    @Autowired FacilityRepository facilities;
    @Autowired ReportingPeriodRepository periods;
    @Autowired ProductRepository products;
    @Autowired ProductFootprintRepository footprints;
    @Autowired SigningService signing;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean AiServiceClient ai;
    UUID orgId, periodId, productId, documentId;

    @BeforeEach void setup() {
        var owner = TestTenant.registerAndLogin(auth, "Merkle issuance test");
        orgId = owner.organizationId();
        var facility = facilities.saveAndFlush(new Facility(orgId, "Factory", null, "VN", "VN"));
        var period = new ReportingPeriod(orgId, facility.getId(), "2026", LocalDate.of(2026,1,1), LocalDate.of(2026,12,31));
        period.lock(owner.userId());
        periodId = periods.saveAndFlush(period).getId();
        productId = products.saveAndFlush(new Product(orgId, "Sample", null, null, "t")).getId();
        var fp = new ProductFootprint(periodId, productId);
        fp.update(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ONE, "MASS");
        footprints.saveAndFlush(fp);
        var document = new Document(orgId, facility.getId(), periodId, Document.DocType.ELECTRICITY_BILL,
                UUID.randomUUID().toString(), "sample.pdf", "application/pdf", 1, "01".repeat(32), owner.userId());
        document.markEntered(owner.userId());
        documentId = documents.saveAndFlush(document).getId();
        when(ai.passportReadiness(any())).thenReturn(new PassportReadinessResponse("PROVISIONAL", true, 100, 85,
                List.of(), List.of(), List.of(), "test", "RULES", false));
    }
    @AfterEach void logout() { TestTenant.logout(); }

    @Test void issuanceSignsAndStoresSnapshot() {
        var view = service.issue(periodId, productId);
        var passport = passports.findById(view.id()).orElseThrow();
        var snapshot = snapshots.findByPassportId(view.id()).orElseThrow();
        assertThat(passport.getPayload().get("schemaVersion")).isEqualTo(2);
        assertThat(passport.getPayload().get("merkle")).isEqualTo(Map.of("algorithm", "ET-MERKLE-SHA256-V1",
                "root", snapshot.getTree().root(), "leafCount", 1, "scope", "REPORTING_PERIOD"));
        assertThat(snapshot.getOrganizationId()).isEqualTo(orgId);
        assertThat(snapshot.getPeriodId()).isEqualTo(periodId);
        assertThat(snapshot.getTree().leaves().getFirst().documentId()).isEqualTo(documentId);
        assertThat(signing.verify(SigningService.canonicalJson(passport.getPayload()), passport.getSignature(), passport.getKeyId())).isTrue();
    }
    @Test void snapshotFailureRollsBackPassport() {
        // A real DB constraint failure after passport insert proves transaction atomicity.
        jdbc.execute("ALTER TABLE passport_merkle_snapshot ADD CONSTRAINT test_fail_snapshot CHECK (false) NOT VALID");
        long count = passports.count();
        try {
            assertThatThrownBy(() -> service.issue(periodId, productId)).isInstanceOf(RuntimeException.class);
            assertThat(passports.count()).isEqualTo(count);
        } finally { jdbc.execute("ALTER TABLE passport_merkle_snapshot DROP CONSTRAINT test_fail_snapshot"); }
    }
    @Test void legacyPayloadRemainsUnchanged() {
        var payload = SigningService.normalize(Map.of("schemaVersion", 1, "companyName", "Legacy"));
        var canonical = SigningService.canonicalJson(payload);
        var signed = signing.signWithKeyId(canonical);
        var old = passports.saveAndFlush(new Passport(orgId, periodId, productId, payload, signing.sha256Hex(canonical),
                signed.signatureBase64(), "ET-" + UUID.randomUUID().toString().substring(0,12), Passport.Verification.SELF_DECLARED).signedWith(signed.keyId()));
        assertThat(service.verifyPublicCode(old.getPublicCode()).get("signatureValid")).isEqualTo(true);
        assertThat(passports.findById(old.getId()).orElseThrow().getPayload()).isEqualTo(payload);
        assertThat(snapshots.findByPassportId(old.getId())).isEmpty();
    }
    @Test void snapshotSurvivesSourceChanges() {
        var issued = service.issue(periodId, productId);
        var before = snapshots.findByPassportId(issued.id()).orElseThrow().getTree();
        documents.deleteById(documentId);
        var period = periods.findById(periodId).orElseThrow();
        period.unlock(); periods.saveAndFlush(period);
        assertThat(snapshots.findByPassportId(issued.id()).orElseThrow().getTree()).isEqualTo(before);
        assertThat(service.verifyPublicCode(issued.publicCode()).get("signatureValid")).isEqualTo(true);
    }
}
