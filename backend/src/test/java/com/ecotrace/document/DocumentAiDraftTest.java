package com.ecotrace.document;

import com.ecotrace.document.domain.Document;
import com.ecotrace.document.domain.Document.DocType;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentAiDraftTest {
    @Test
    void rereadingAPendingFileReplacesItsPreviousDetectedTypeAndDraft() {
        var doc = pending(DocType.ELECTRICITY_BILL);
        doc.attachAiDraft(Map.of("doc_type", "ELECTRICITY_BILL"), DocType.ELECTRICITY_BILL);
        var latest = Map.<String, Object>of("doc_type", "BILL_OF_LADING");
        doc.attachAiDraft(latest, DocType.BILL_OF_LADING);
        assertThat(doc.getDocType()).isEqualTo(DocType.BILL_OF_LADING);
        assertThat(doc.getAiExtraction()).isEqualTo(latest);
        assertThat(doc.getStatus()).isEqualTo(Document.Status.PENDING_ENTRY);
    }

    @Test
    void preservesAnExplicitlyDifferentDocumentType() {
        var doc = pending(DocType.MATERIAL_INVOICE);
        doc.attachAiDraft(Map.of("doc_type", "ELECTRICITY_BILL"), DocType.ELECTRICITY_BILL);
        doc.attachAiDraft(Map.of("doc_type", "BILL_OF_LADING"), DocType.BILL_OF_LADING);
        assertThat(doc.getDocType()).isEqualTo(DocType.MATERIAL_INVOICE);
    }

    private static Document pending(DocType type) {
        return new Document(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), type,
                "sample", "sample.jpg", "image/jpeg", 100L, "sample", UUID.randomUUID());
    }
}
