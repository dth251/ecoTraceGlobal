package com.ecotrace.passport;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import com.ecotrace.support.TestTenant;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class PublicMerkleProofIT extends PassportMerkleIssuanceIT {
    @Autowired MockMvc mvc;
    @Autowired MerkleProofService proofs;
    @Autowired PassportReadinessService readiness;
    private final String hash = "01".repeat(32);
    private String route(String code) { return "/public/verify/" + code + "/proof"; }

    @Test void publicProofWorksWithoutLoginAndContainsNoPrivateFields() throws Exception {
        var issued = service.issue(periodId, productId);
        documents.deleteById(documentId);
        TestTenant.logout();
        var response = mvc.perform(get(route(issued.publicCode())).param("sha256", hash.toUpperCase()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.signatureValid").value(true)).andExpect(jsonPath("$.path").isEmpty())
                .andExpect(jsonPath("$.leafCount").value(1)).andExpect(jsonPath("$.fileSha256").value(hash))
                .andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain("documentId", "fileName", "organizationId", "levels", "leaves", "storage");
        mvc.perform(get("/public/verify/" + issued.publicCode())).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.merkle.scope").value("REPORTING_PERIOD"));
    }
    @Test void errorsAreDistinctAndRevocationDoesNotEraseHistory() throws Exception {
        var issued = service.issue(periodId, productId);
        var ownerAuth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        mvc.perform(get(route(issued.publicCode())).param("sha256", "bad")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DOCUMENT_HASH"));
        mvc.perform(get(route("unknown")).param("sha256", hash)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PASSPORT_NOT_FOUND"));
        mvc.perform(get(route(issued.publicCode())).param("sha256", "02".repeat(32))).andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.code").value("DOCUMENT_NOT_IN_PASSPORT"));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(ownerAuth);
        service.revoke(issued.id(),"Test revocation");
        mvc.perform(get(route(issued.publicCode())).param("sha256", hash)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVOKED"));
        mvc.perform(get(route(issued.publicCode())).param("sha256", "02".repeat(32))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.details.status").value("REVOKED")).andExpect(jsonPath("$.details.signatureValid").value(true));
    }
    @Test void remappedLookupCodeCannotValidateAnotherSignedCode() throws Exception {
        var issued = service.issue(periodId, productId);
        jdbc.update("UPDATE passport SET public_code = 'ET-REMAPPED' WHERE id = ?", issued.id());
        mvc.perform(get(route("ET-REMAPPED")).param("sha256", hash)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MERKLE_INTEGRITY_ERROR"));
        mvc.perform(get("/public/verify/ET-REMAPPED")).andExpect(status().isOk()).andExpect(jsonPath("$.signatureValid").value(false));
        readiness.audit("ET-REMAPPED", "en");
        org.mockito.Mockito.verify(ai).passportReadiness(org.mockito.ArgumentMatchers.argThat(request ->
                "ISSUED".equals(request.stage()) && Boolean.FALSE.equals(request.signatureValid())));
    }
    @Test void legacyIsUnsupportedAndSignatureAndSnapshotTamperingAreIntegrityErrors() throws Exception {
        var issued = service.issue(periodId, productId);
        jdbc.update("UPDATE passport_merkle_snapshot SET tree = jsonb_set(tree, '{root}', to_jsonb(?::text)) WHERE passport_id = ?", "00".repeat(32), issued.id());
        mvc.perform(get(route(issued.publicCode())).param("sha256", hash)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MERKLE_INTEGRITY_ERROR"));
        var legacy = SigningService.normalize(java.util.Map.of("schemaVersion", 1));
        var canonical = SigningService.canonicalJson(legacy);
        var signed = signing.signWithKeyId(canonical);
        jdbc.update("UPDATE passport SET payload = ?::jsonb, signature = ?, payload_hash = ?, key_id = ? WHERE id = ?",
                canonical, signed.signatureBase64(), signing.sha256Hex(canonical), signed.keyId(), issued.id());
        mvc.perform(get(route(issued.publicCode())).param("sha256", hash)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MERKLE_UNAVAILABLE"));
        jdbc.update("UPDATE passport SET signature = 'bad' WHERE id = ?", issued.id());
        mvc.perform(get(route(issued.publicCode())).param("sha256", hash)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MERKLE_INTEGRITY_ERROR"));
        jdbc.update("UPDATE passport SET payload = jsonb_set(payload, '{schemaVersion}', '1') - 'merkle' WHERE id = ?", issued.id());
        // An altered signed payload is never treated as a valid legacy passport.
        mvc.perform(get(route(issued.publicCode())).param("sha256", hash)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MERKLE_INTEGRITY_ERROR"));
    }
    @Test void lookupNeverFallsBackToAnotherPassport() throws Exception {
        var issued = service.issue(periodId, productId);
        var document = documents.findById(documentId).orElseThrow();
        var owner = com.ecotrace.common.tenant.TenantContext.userId();
        var second = new com.ecotrace.document.domain.Document(orgId, document.getFacilityId(), periodId,
                com.ecotrace.document.domain.Document.DocType.ELECTRICITY_BILL, java.util.UUID.randomUUID().toString(),
                "second.pdf", "application/pdf", 1, "02".repeat(32), owner);
        second.markEntered(owner); documents.saveAndFlush(second);
        var newer = service.replace(issued.id(),"Newer document set");
        assertThat(proofs.proof(newer.publicCode(), "02".repeat(32)).leafCount()).isEqualTo(2);
        mvc.perform(get(route(issued.publicCode())).param("sha256", "02".repeat(32))).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DOCUMENT_NOT_IN_PASSPORT"));
    }
}
