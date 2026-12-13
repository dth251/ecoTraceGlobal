package com.ecotrace.reconciliation;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.ai.dto.AiDtos.*;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.reconciliation.check.ShipmentMatchCheck;
import com.ecotrace.reconciliation.domain.ThresholdKey;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static com.ecotrace.reconciliation.Fixtures.activity;
import static com.ecotrace.reconciliation.Fixtures.context;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** B5: vận đơn khớp hóa đơn nguyên liệu khi khối lượng lệch ≤ 5% và cách nhau ≤ 30 ngày. */
class ShipmentMatchCheckTest {

    private final ShipmentMatchClient client = mock(ShipmentMatchClient.class);
    private final ShipmentMatchCheck check = new ShipmentMatchCheck(new UnitConverter(), client);

    private static ActivityData shipment(String weightKg, LocalDate date) {
        return activity(ActivityCategory.UPSTREAM_TRANSPORT, "SEA", "100", "tkm", date,
                Map.of("form", Map.of("weightKg", weightKg, "distanceKm", "500", "mode", "SEA")));
    }

    private static ActivityData invoice(String kg, LocalDate date) {
        return activity(ActivityCategory.PURCHASED_MATERIAL, "STEEL", kg, "kg", date);
    }

    private CheckResult run(List<ActivityData> acts) {
        return check.run(context(acts, "100", Fixtures.textileNorms()));
    }

    @Test
    void passesWhenEveryShipmentHasAMatchingInvoice() {
        CheckResult r = run(List.of(
                shipment("20000", LocalDate.of(2026, 3, 5)), invoice("20400", LocalDate.of(2026, 3, 1)),
                shipment("15000", LocalDate.of(2026, 6, 20)), invoice("15000", LocalDate.of(2026, 6, 25)),
                invoice("3000", LocalDate.of(2026, 7, 1))));   // mua trong nước, không có vận đơn: không báo
        assertThat(r.status()).isEqualTo(CheckStatus.PASSED);
        assertThat(r.details()).containsEntry("matched", 2).containsEntry("unmatched", 0);
    }

    @Test
    void warnsWhenWeightIsOffOrDatesAreTooFarApart() {
        CheckResult r = run(List.of(
                shipment("20000", LocalDate.of(2026, 3, 5)), invoice("18000", LocalDate.of(2026, 3, 1)),   // lệch 11%
                shipment("15000", LocalDate.of(2026, 6, 1)), invoice("15000", LocalDate.of(2026, 8, 1)))); // cách 61 ngày
        assertThat(r.status()).isEqualTo(CheckStatus.WARNING);
        assertThat(r.details()).containsEntry("unmatched", 2);
        assertThat(r.message()).contains("2/2");
    }

    @Test
    void eachInvoiceIsUsedOnlyOnceAndTheClosestWeightWins() {
        CheckResult r = run(List.of(
                shipment("10000", LocalDate.of(2026, 4, 1)),
                shipment("10000", LocalDate.of(2026, 4, 2)),
                invoice("10100", LocalDate.of(2026, 4, 3)),
                invoice("10010", LocalDate.of(2026, 4, 3))));
        assertThat(r.status()).isEqualTo(CheckStatus.PASSED);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> pairs = (List<Map<String, Object>>) r.details().get("pairs");
        assertThat(pairs).hasSize(2);
        assertThat((java.math.BigDecimal) pairs.get(0).get("weightDeviationPct")).isEqualByComparingTo("0.10");
    }

    @Test
    void skipsWhenThereAreNoShipmentsWithWeight() {
        assertThat(run(List.of(invoice("1000", LocalDate.of(2026, 1, 1)))).status()).isEqualTo(CheckStatus.SKIPPED);
        ActivityData imported = activity(ActivityCategory.UPSTREAM_TRANSPORT, "ROAD", "50", "tkm", LocalDate.of(2026, 1, 1));
        var result = run(List.of(imported));
        assertThat(result.status()).isEqualTo(CheckStatus.SKIPPED);
        assertThat(result.details()).containsEntry("skippedNoWeight", 1);
    }

    @Test
    void reportUsesEvidenceAndReturnsBothDocumentIds() {
        var shipment = cottonShipment();
        var correct = cottonInvoice("1250", "An Phú");
        var wrong = cottonInvoice("1250", "Minh Long");
        when(client.compare(any())).thenAnswer(call -> {
            ShipmentMatchRequest request = call.getArgument(0);
            var entry = request.shipments().getFirst();
            assertThat(entry.shipperName()).isEqualTo("An Phú");
            assertThat(entry.cargoGroup()).isEqualTo("COTTON");
            assertThat(entry.candidates()).extracting(MaterialToCompare::sellerName)
                    .containsExactlyInAnyOrder("An Phú", "Minh Long");
            return Optional.of(new ShipmentMatchResponse(List.of(new ShipmentComparisons(shipment.getId(), List.of(
                    new MaterialComparison(wrong.getId(), EvidenceMatch.DIFFERENT, EvidenceMatch.MATCH),
                    new MaterialComparison(correct.getId(), EvidenceMatch.MATCH, EvidenceMatch.MATCH))))));
        });
        var result = run(List.of(shipment, wrong, correct));
        assertThat(result.status()).isEqualTo(CheckStatus.PASSED);
        assertThat(rows(result, "pairs")).singleElement().satisfies(pair -> assertThat(pair)
                .containsEntry("materialDocumentId", correct.getSourceDocumentId())
                .containsEntry("reason", "CONTEXT_MATCH"));
        assertThat(result.documentIds()).containsExactly(shipment.getSourceDocumentId(), correct.getSourceDocumentId());
    }

    @Test
    void equalNumericRankNeverUsesUuidAsEvidence() {
        var day = LocalDate.of(2026, 12, 15);
        var shipment = shipment("1250", day);
        var first = cottonInvoice("1250", "An Phú");
        var second = cottonInvoice("1250", "Minh Long");
        var result = run(List.of(shipment, first, second));
        assertThat(result.status()).isEqualTo(CheckStatus.WARNING);
        assertThat(rows(result, "unmatchedDetails")).singleElement()
                .satisfies(detail -> assertThat(detail).containsEntry("reason", "AMBIGUOUS")
                        .containsEntry("candidateCount", 2));
        assertThat(result.details()).isEqualTo(run(List.of(second, first, shipment)).details());
        verifyNoInteractions(client);
    }

    @Test
    void foreignResponseIdAndServiceOutageRequireReview() {
        var shipment = cottonShipment();
        var material = cottonInvoice("1250", "An Phú");
        doReturn(Optional.empty(), Optional.of(new ShipmentMatchResponse(List.of(
                new ShipmentComparisons(shipment.getId(), List.of(new MaterialComparison(UUID.randomUUID(),
                        EvidenceMatch.MATCH, EvidenceMatch.MATCH))))))).when(client).compare(any());
        for (int attempt = 0; attempt < 2; attempt++) {
            var result = run(List.of(shipment, material));
            assertThat(result.status()).isEqualTo(CheckStatus.WARNING);
            assertThat(rows(result, "unmatchedDetails")).singleElement().satisfies(row ->
                    assertThat(row).containsEntry("reason", "EVIDENCE_UNAVAILABLE"));
        }
    }

    @Test
    void usesMassConversionAndIncludesConfiguredBoundary() {
        var date = LocalDate.of(2026, 12, 15);
        var material = activity(ActivityCategory.PURCHASED_MATERIAL, "COTTON", "1", "t", date.minusDays(30));
        assertThat(run(List.of(shipment("1050", date), material)).status()).isEqualTo(CheckStatus.PASSED);
        assertThat(run(List.of(shipment("1051", date), material)).status()).isEqualTo(CheckStatus.WARNING);
        assertThat(run(List.of(shipment("1050", date.plusDays(1)), material)).status()).isEqualTo(CheckStatus.WARNING);
        var norms = new EffectiveNorms(null, Map.of(),
                Map.of(ThresholdKey.SHIPMENT_WEIGHT_TOLERANCE_PCT, BigDecimal.ONE));
        assertThat(check.run(context(List.of(shipment("1050", date), material), "100", norms)).status())
                .isEqualTo(CheckStatus.WARNING);
    }

    @Test
    void aDocumentCannotBeUsedTwiceEvenIfItHasTwoActivities() {
        var date = LocalDate.of(2026, 12, 15);
        var document = UUID.randomUUID();
        var result = run(List.of(shipment("1250", date), shipment("1250", date.plusDays(1)),
                invoice("1250", date).withEvidence(document, null, Map.of()),
                invoice("1240", date).withEvidence(document, null, Map.of())));
        assertThat(result.details()).containsEntry("matched", 1).containsEntry("unmatched", 1);
        assertThat(rows(result, "unmatchedDetails")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("reason", "ALREADY_USED"));
    }

    @Test
    void tooManyCandidatesRequireReviewWithoutCallingService() {
        var activities = new java.util.ArrayList<ActivityData>();
        activities.add(cottonShipment());
        IntStream.range(0, 33).mapToObj(i -> cottonInvoice("1250", "An Phú")).forEach(activities::add);
        var result = run(activities);
        assertThat(rows(result, "unmatchedDetails")).singleElement().satisfies(row -> {
            assertThat(row).containsEntry("reason", "TOO_MANY_CANDIDATES").containsEntry("candidateCount", 33);
            assertThat((List<?>) row.get("candidates")).hasSize(32);
        });
        verifyNoInteractions(client);
    }

    private static ActivityData cottonShipment() {
        return shipment("1250", LocalDate.of(2026, 12, 15)).withEvidence(UUID.randomUUID(), null,
                Map.of("form", Map.of("weightKg", 1250), "shipmentEvidence",
                        Map.of("shipperName", "An Phú", "cargoGroup", "COTTON")));
    }

    private static ActivityData cottonInvoice(String weight, String supplier) {
        return activity(ActivityCategory.PURCHASED_MATERIAL, "COTTON", weight, "kg", LocalDate.of(2026, 12, 14))
                .withEvidence(UUID.randomUUID(), null, Map.of("form", Map.of("supplier", supplier)));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(CheckResult result, String key) {
        return (List<Map<String, Object>>) result.details().get(key);
    }
}
