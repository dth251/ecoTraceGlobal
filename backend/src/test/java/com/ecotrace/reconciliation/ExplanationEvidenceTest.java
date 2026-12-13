package com.ecotrace.reconciliation;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.reconciliation.check.EnergyIntensityCheck;
import com.ecotrace.reconciliation.check.MassBalanceCheck;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ExplanationEvidenceTest {
    @Test
    void usesTheCalculatedMassAndEnergyFacts() {
        var date = LocalDate.of(2026, 3, 15);
        var context = Fixtures.context(List.of(
                Fixtures.activity(ActivityCategory.PURCHASED_MATERIAL, "COTTON", "950", "kg", date),
                Fixtures.activity(ActivityCategory.ELECTRICITY, "GRID", "0", "kWh", date)
        ), "0.85", Fixtures.textileNorms());
        var mass = new MassBalanceCheck(new UnitConverter()).run(context);
        var energy = new EnergyIntensityCheck(new UnitConverter()).run(context);
        var evidence = ExplanationEvidence.prepare(
                ReconciliationReport.of(UUID.randomUUID(), null, List.of(mass, energy)));

        assertThat(evidence.get(0).items().getFirst().facts()).containsExactlyInAnyOrderEntriesOf(
                Map.of("actual_kg", "950.00", "expected_kg", "1000.00", "deviation_pct", "-5.00"));
        assertThat(evidence.get(1).items().getFirst().facts()).containsExactlyInAnyOrderEntriesOf(
                Map.of("actual_kwh_t", "0.0", "norm_min", "500", "norm_max", "5000"));
    }

    @ParameterizedTest
    @CsvSource({"NO_ELIGIBLE_CANDIDATE,0", "ALREADY_USED,1", "TOO_MANY_CANDIDATES,33",
            "EVIDENCE_UNAVAILABLE,1", "CONFLICTING_EVIDENCE,1", "AMBIGUOUS,2"})
    void onlyCitesDocumentsForTheSelectedWarning(String reason, int count) {
        UUID shipment = UUID.randomUUID(), candidate = UUID.randomUUID(), unrelated = UUID.randomUUID();
        Map<String, Object> row = Map.of("reason", reason, "candidateCount", count, "shipmentDocumentId", shipment,
                "candidates", count == 0 ? List.of() : List.of(
                        Map.of("materialDocumentId", candidate), Map.of("materialDocumentId", candidate)));
        var group = prepareShipment(CheckStatus.WARNING, List.of(), List.of(row), List.of(shipment, candidate, unrelated));
        var item = group.items().getFirst();
        assertThat(item.reason()).isEqualTo(reason);
        assertThat(item.facts()).isEqualTo(Map.of("candidate_count", Integer.toString(count)));
        assertThat(item.documents()).extracting(ExplanationEvidence.ReferenceCandidate::id)
                .containsExactlyElementsOf(count == 0 ? List.of(shipment) : List.of(shipment, candidate));
    }

    @ParameterizedTest
    @CsvSource({"CONTEXT_MATCH", "NUMERIC_MATCH"})
    void preservesTheMatchedPairAndZero(String reason) {
        UUID shipment = UUID.randomUUID(), matched = UUID.randomUUID();
        var group = prepareShipment(CheckStatus.PASSED, List.of(Map.of("reason", reason,
                "shipmentDocumentId", shipment, "materialDocumentId", matched, "daysApart", 0,
                "weightDeviationPct", new BigDecimal("0.00"))), List.of(), List.of(shipment, matched));
        var item = group.items().getFirst();
        assertThat(item.reason()).isEqualTo(reason);
        assertThat(item.facts()).containsEntry("days_apart", "0").containsEntry("weight_deviation_pct", "0.00");
        assertThat(item.documents()).extracting(ExplanationEvidence.ReferenceCandidate::role)
                .containsExactly(ExplanationDtos.Role.SHIPMENT, ExplanationDtos.Role.MATCHED);
    }

    @Test
    void capsWarningCasesAndNeverPromotesActivityIdsToDocuments() {
        UUID activity = UUID.randomUUID();
        Map<String, Object> row = Map.of("reason", "NO_ELIGIBLE_CANDIDATE", "candidateCount", 0,
                "shipmentActivityId", activity, "candidates", List.of());
        var group = prepareShipment(CheckStatus.WARNING, List.of(), java.util.Collections.nCopies(6, row), List.of(activity));
        assertThat(group.totalCases()).isEqualTo(6);
        assertThat(group.items()).hasSize(5).allSatisfy(item -> assertThat(item.documents()).isEmpty());
    }

    @Test
    void skippedAndMissingNumericFactsStayDistinct() {
        var skipped = CheckResult.skipped("MASS_BALANCE", "Thiếu dữ liệu.", "Missing data.");
        var missing = new CheckResult("ENERGY_INTENSITY", CheckStatus.WARNING, "gốc", "original", null,
                null, "kWh/t", Map.of("normMin", 10, "normMax", 20), List.of(), List.of());
        var groups = ExplanationEvidence.prepare(ReconciliationReport.of(UUID.randomUUID(), null, List.of(skipped, missing)));
        assertThat(groups.getFirst().items().getFirst().reason()).isEqualTo("SKIPPED");
        assertThat(groups.getLast().items().getFirst().reason()).isEqualTo("UNAVAILABLE");
    }

    @Test
    void continuityUsesGroupCountAndKeepsMonthOrder() {
        var check = new CheckResult("PERIOD_CONTINUITY", CheckStatus.FAILED, "gốc", "original", null, null, null,
                Map.of("monthsChecked", 12, "duplicateGroups", List.of(List.of(UUID.randomUUID(), UUID.randomUUID())),
                        "missingElectricityMonths", List.of("2026-01", "2026-02", "2026-03", "2026-04"),
                        "monthsWithSeveralElectricityBills", List.of("2026-05")), List.of(), List.of());
        var item = ExplanationEvidence.prepare(ReconciliationReport.of(UUID.randomUUID(), null, List.of(check)))
                .getFirst().items().getFirst();
        assertThat(item.facts()).containsEntry("duplicate_groups", "1").containsEntry("missing_count", "4")
                .containsEntry("missing", "2026-01, 2026-02, 2026-03").containsEntry("multiple", "2026-05");
    }

    private ExplanationEvidence.PreparedGroup prepareShipment(CheckStatus status, List<?> pairs, List<?> unmatched,
                                                               List<UUID> documents) {
        var check = new CheckResult("SHIPMENT_MATCH", status, "gốc", "original", null, null, null,
                Map.of("shipments", pairs.size() + unmatched.size(), "matched", pairs.size(),
                        "unmatched", unmatched.size(), "skippedNoWeight", 0, "pairs", pairs, "unmatchedDetails", unmatched),
                List.of(), documents);
        return ExplanationEvidence.prepare(ReconciliationReport.of(UUID.randomUUID(), null, List.of(check))).getFirst();
    }
}
