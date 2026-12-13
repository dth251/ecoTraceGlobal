package com.ecotrace.reconciliation;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.UUID;

/** Display-only additions to the reconciliation report returned by B7. */
public final class ExplanationDtos {
    private ExplanationDtos() {}

    public enum Source { TEMPLATE, GEMINI, BACKEND }

    public enum Role { SHIPMENT, MATCHED, CANDIDATE, RELATED }

    public record ExplainedReport(ReconciliationReport report, List<ExplanationGroup> explanations) {}

    public record ExplanationGroup(String code, CheckStatus status, int totalCases, List<ExplanationItem> items) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ExplanationItem(
            String key, String reason, Source source, String textVi, String textEn,
            String nextVi, String nextEn, List<DocumentReference> documents) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DocumentReference(UUID id, Role role, String fileName) {}
}
