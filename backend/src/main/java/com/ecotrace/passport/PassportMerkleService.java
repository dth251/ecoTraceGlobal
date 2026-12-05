package com.ecotrace.passport;

import com.ecotrace.common.tenant.TenantContext;
import com.ecotrace.document.DocumentRepository;
import com.ecotrace.document.domain.Document;
import com.ecotrace.organization.service.OrganizationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** Preview only. G2 must persist a snapshot at issuance, never rebuild an old passport from live data. */
@Service
public class PassportMerkleService {
    private final OrganizationService organizations;
    private final DocumentRepository documents;

    public record Snapshot(UUID organizationId, UUID periodId, MerkleTree.Tree tree) { }

    public PassportMerkleService(OrganizationService organizations, DocumentRepository documents) {
        this.organizations = organizations;
        this.documents = documents;
    }

    @Transactional(readOnly = true)
    public Snapshot snapshot(UUID periodId) {
        organizations.requirePeriod(periodId);
        UUID organizationId = TenantContext.organizationId();
        var inputs = documents.findAllByOrganizationIdAndPeriodIdAndStatusOrderByCreatedAtDesc(
                        organizationId, periodId, Document.Status.ENTERED).stream()
                .map(document -> new MerkleTree.Input(document.getId(), document.getSha256())).toList();
        return new Snapshot(organizationId, periodId, MerkleTree.build(inputs));
    }
}
