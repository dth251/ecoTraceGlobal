package com.ecotrace.passport;

import com.ecotrace.auth.AuthController;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.document.DocumentRepository;
import com.ecotrace.document.domain.Document;
import com.ecotrace.organization.domain.Facility;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.repository.FacilityRepository;
import com.ecotrace.organization.repository.ReportingPeriodRepository;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import com.ecotrace.support.TestTenant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class PassportMerkleServiceIT extends PostgresIntegrationTestSupport {
    @Autowired AuthController auth;
    @Autowired PassportMerkleService service;
    @Autowired DocumentRepository documents;
    @Autowired FacilityRepository facilities;
    @Autowired ReportingPeriodRepository periods;
    @Autowired PassportRepository passports;

    @AfterEach void logout() { TestTenant.logout(); }

    private ReportingPeriod period(UUID orgId) {
        var facility = facilities.saveAndFlush(new Facility(orgId, "Merkle factory", null, "VN", "VN"));
        return periods.saveAndFlush(new ReportingPeriod(orgId, facility.getId(), "Test period",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)));
    }

    private Document document(ReportingPeriod period, UUID userId, int hashValue, Document.Status status) {
        var document = new Document(period.getOrganizationId(), period.getFacilityId(), period.getId(),
                Document.DocType.ELECTRICITY_BILL, UUID.randomUUID().toString(), "test.pdf", "application/pdf", 1,
                String.format("%064x", hashValue), userId);
        if (status == Document.Status.ENTERED) document.markEntered(userId);
        if (status == Document.Status.REJECTED) document.reject("test-only rejected");
        return documents.saveAndFlush(document);
    }

    @Test void queryIsolatesTenantPeriodAndConfirmationWithoutWritingPassport() {
        var owner = TestTenant.registerAndLogin(auth, "Merkle A");
        var loginA = SecurityContextHolder.getContext().getAuthentication();
        var target = period(owner.organizationId());
        var otherPeriod = period(owner.organizationId());
        var included = document(target, owner.userId(), 1, Document.Status.ENTERED);
        document(target, owner.userId(), 2, Document.Status.PENDING_ENTRY);
        document(target, owner.userId(), 3, Document.Status.REJECTED);
        document(otherPeriod, owner.userId(), 4, Document.Status.ENTERED);
        var otherOwner = TestTenant.registerAndLogin(auth, "Merkle B");
        var otherTenantPeriod = period(otherOwner.organizationId());
        document(otherTenantPeriod, otherOwner.userId(), 5, Document.Status.ENTERED);
        SecurityContextHolder.getContext().setAuthentication(loginA);
        long passportCount = passports.count(), documentCount = documents.count();
        var snapshot = service.snapshot(target.getId());
        assertThat(snapshot.tree().leaves()).extracting(MerkleTree.Leaf::documentId).containsExactly(included.getId());
        assertThat(snapshot.organizationId()).isEqualTo(owner.organizationId());
        assertThat(target.isLocked()).isFalse();
        assertThatThrownBy(() -> service.snapshot(otherTenantPeriod.getId())).isInstanceOf(ApiException.class);
        assertThat(passports.count()).isEqualTo(passportCount);
        assertThat(documents.count()).isEqualTo(documentCount);
        assertThat(documents.findById(included.getId()).orElseThrow().getStatus()).isEqualTo(Document.Status.ENTERED);
    }
}
