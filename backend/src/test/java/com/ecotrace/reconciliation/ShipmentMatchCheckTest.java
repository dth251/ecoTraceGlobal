package com.ecotrace.reconciliation;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.reconciliation.check.ShipmentMatchCheck;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static com.ecotrace.reconciliation.Fixtures.activity;
import static com.ecotrace.reconciliation.Fixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

/** B5: vận đơn khớp hóa đơn nguyên liệu khi khối lượng lệch ≤ 5% và cách nhau ≤ 30 ngày. */
class ShipmentMatchCheckTest {

    private final ShipmentMatchCheck check = new ShipmentMatchCheck(new UnitConverter());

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
        assertThat(run(List.of(imported)).status()).isEqualTo(CheckStatus.SKIPPED);
    }
}
