package com.ecotrace.passport;

import com.ecotrace.auth.AuthPrincipal;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.document.DocumentRepository;
import com.ecotrace.document.domain.Document;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.domain.Role;
import com.ecotrace.organization.service.OrganizationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PassportMerkleServiceTest {
    private final OrganizationService organizations = mock(OrganizationService.class);
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final UUID organizationId = UUID.randomUUID(), periodId = UUID.randomUUID();

    private PassportMerkleService service() {
        var principal = new AuthPrincipal(UUID.randomUUID(), organizationId, "test@example.test", Role.OWNER);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));
        return new PassportMerkleService(organizations, documents);
    }

    @AfterEach void logout() { SecurityContextHolder.clearContext(); }

    @Test void rejectsUnauthorizedPeriodBeforeReadingDocuments() {
        var service = service();
        when(organizations.requirePeriod(periodId)).thenThrow(ApiException.notFound("period", periodId));
        assertThatThrownBy(() -> service.snapshot(periodId)).isInstanceOf(ApiException.class);
        verifyNoInteractions(documents);
    }

    @Test void snapshotsConfirmedDocumentsWithoutRequiringLockedPeriod() {
        var service = service();
        when(organizations.requirePeriod(periodId)).thenReturn(mock(ReportingPeriod.class));
        var document = mock(Document.class);
        UUID documentId = UUID.randomUUID();
        when(document.getId()).thenReturn(documentId);
        when(document.getSha256()).thenReturn("a".repeat(64));
        when(documents.findAllByOrganizationIdAndPeriodIdAndStatusOrderByCreatedAtDesc(
                organizationId, periodId, Document.Status.ENTERED)).thenReturn(List.of(document));
        var snapshot = service.snapshot(periodId);
        assertThat(snapshot.organizationId()).isEqualTo(organizationId);
        assertThat(snapshot.periodId()).isEqualTo(periodId);
        assertThat(snapshot.tree().leaves()).containsExactly(new MerkleTree.Leaf(documentId, "a".repeat(64), 0));
        var order = inOrder(organizations, documents);
        order.verify(organizations).requirePeriod(periodId);
        order.verify(documents).findAllByOrganizationIdAndPeriodIdAndStatusOrderByCreatedAtDesc(
                organizationId, periodId, Document.Status.ENTERED);
        verifyNoMoreInteractions(organizations, documents);
    }

    @Test void emptyPeriodIsNotAnEmptyValidCommitment() {
        var service = service();
        when(organizations.requirePeriod(periodId)).thenReturn(mock(ReportingPeriod.class));
        when(documents.findAllByOrganizationIdAndPeriodIdAndStatusOrderByCreatedAtDesc(
                organizationId, periodId, Document.Status.ENTERED)).thenReturn(List.of());
        assertThatThrownBy(() -> service.snapshot(periodId)).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getCode()).isEqualTo("MERKLE_NO_CONFIRMED_DOCUMENTS"));
    }
}
