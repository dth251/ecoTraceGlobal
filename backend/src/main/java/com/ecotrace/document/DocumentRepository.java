package com.ecotrace.document;

import com.ecotrace.document.domain.Document;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<Document, UUID> {

    interface ExplanationDocumentView {
        UUID getId();
        String getFileName();
        Document.DocType getDocType();
    }

    @Query("""
            select d.id as id, d.fileName as fileName, d.docType as docType
            from Document d
            where d.organizationId = :orgId and d.periodId = :periodId and d.facilityId = :facilityId
              and d.status = :status and d.id in :ids
            """)
    List<ExplanationDocumentView> findExplanationDocuments(
            @Param("orgId") UUID orgId, @Param("periodId") UUID periodId,
            @Param("facilityId") UUID facilityId, @Param("status") Document.Status status,
            @Param("ids") Collection<UUID> ids);

    List<Document> findAllByOrganizationIdAndPeriodIdOrderByCreatedAtDesc(UUID organizationId, UUID periodId);

    List<Document> findAllByOrganizationIdAndPeriodIdAndStatusOrderByCreatedAtDesc(
            UUID organizationId, UUID periodId, Document.Status status);

    Optional<Document> findByIdAndOrganizationId(UUID id, UUID organizationId);

    boolean existsByOrganizationIdAndSha256(UUID organizationId, String sha256);

    Optional<Document> findByOrganizationIdAndSha256(UUID organizationId, String sha256);
}

