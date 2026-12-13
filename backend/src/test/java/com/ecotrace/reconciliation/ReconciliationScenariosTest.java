package com.ecotrace.reconciliation;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.reconciliation.check.EnergyIntensityCheck;
import com.ecotrace.reconciliation.check.MassBalanceCheck;
import com.ecotrace.reconciliation.check.PeriodContinuityCheck;
import com.ecotrace.reconciliation.check.ShipmentMatchCheck;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static com.ecotrace.reconciliation.Fixtures.activity;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * B10 – Bộ dữ liệu kiểm thử có lỗi cài sẵn, chạy qua cả 4 kiểm tra cùng lúc.
 * Dữ liệu gốc: xưởng may năm 2026 (đã kết thúc), 100 t sản phẩm, 118 t bông, mỗi tháng 16.000 kWh,
 * 2 vận đơn khớp hóa đơn. Mỗi kịch bản cài đúng một lỗi thường gặp và nêu kiểm tra nào phải bắt được.
 */
class ReconciliationScenariosTest {

    private static final Clock END_OF_2026 = Clock.fixed(
            LocalDate.of(2027, 1, 15).atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

    private final List<ReconciliationCheck> checks = List.of(
            new MassBalanceCheck(new UnitConverter()),
            new EnergyIntensityCheck(new UnitConverter()),
            new ShipmentMatchCheck(new UnitConverter(), org.mockito.Mockito.mock(ShipmentMatchClient.class)),
            PeriodContinuityCheck.withClock(END_OF_2026));

    private static List<ActivityData> cleanYear() {
        List<ActivityData> acts = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            acts.add(activity(ActivityCategory.ELECTRICITY, "GRID", String.valueOf(16000 + m), "kWh", LocalDate.of(2026, m, 28)));
        }
        acts.add(activity(ActivityCategory.PURCHASED_MATERIAL, "COTTON", "70000", "kg", LocalDate.of(2026, 3, 2)));
        acts.add(activity(ActivityCategory.PURCHASED_MATERIAL, "POLYESTER", "48000", "kg", LocalDate.of(2026, 8, 5)));
        acts.add(shipment("70000", LocalDate.of(2026, 3, 10)));
        acts.add(shipment("48000", LocalDate.of(2026, 8, 1)));
        return acts;
    }

    private static ActivityData shipment(String weightKg, LocalDate date) {
        return activity(ActivityCategory.UPSTREAM_TRANSPORT, "SEA", "100", "tkm", date,
                Map.of("form", Map.of("weightKg", weightKg)));
    }

    private static Arguments scenario(String name, Consumer<List<ActivityData>> fault, CheckStatus overall,
                                      Map<String, CheckStatus> expected) {
        return Arguments.of(name, fault, overall, expected);
    }

    static Stream<Arguments> scenarios() {
        return Stream.of(
                scenario("Dữ liệu sạch", acts -> { }, CheckStatus.PASSED, Map.of(
                        "MASS_BALANCE", CheckStatus.PASSED, "ENERGY_INTENSITY", CheckStatus.PASSED,
                        "SHIPMENT_MATCH", CheckStatus.PASSED, "PERIOD_CONTINUITY", CheckStatus.PASSED)),
                scenario("AI đọc thừa số 0 ở hóa đơn điện tháng 5", acts -> acts.set(4,
                        activity(ActivityCategory.ELECTRICITY, "GRID", "1600050", "kWh", LocalDate.of(2026, 5, 28))),
                        CheckStatus.FAILED, Map.of("ENERGY_INTENSITY", CheckStatus.FAILED)),
                scenario("Nhập một hóa đơn điện hai lần", acts -> acts.add(
                        activity(ActivityCategory.ELECTRICITY, "GRID", "16007", "kWh", LocalDate.of(2026, 7, 28))),
                        CheckStatus.FAILED, Map.of("PERIOD_CONTINUITY", CheckStatus.FAILED)),
                scenario("Thiếu hóa đơn điện tháng 9 và 10", acts -> {
                    acts.remove(9);
                    acts.remove(8);
                }, CheckStatus.WARNING, Map.of("PERIOD_CONTINUITY", CheckStatus.WARNING)),
                // 70 t so với 117,6 t cần: lệch 40,5%, vượt ngưỡng sai 40%
                scenario("Thiếu hóa đơn nguyên liệu polyester (vận đơn vẫn còn)", acts -> acts.remove(13),
                        CheckStatus.FAILED, Map.of("MASS_BALANCE", CheckStatus.FAILED, "SHIPMENT_MATCH", CheckStatus.WARNING)),
                scenario("Nhập khối lượng bông bằng tấn nhưng ghi đơn vị kg", acts -> acts.set(12,
                        activity(ActivityCategory.PURCHASED_MATERIAL, "COTTON", "70", "kg", LocalDate.of(2026, 3, 2))),
                        CheckStatus.FAILED, Map.of("MASS_BALANCE", CheckStatus.FAILED, "SHIPMENT_MATCH", CheckStatus.WARNING)),
                scenario("Vận đơn ghi sai khối lượng", acts -> acts.set(14, shipment("80000", LocalDate.of(2026, 3, 10))),
                        CheckStatus.WARNING, Map.of("SHIPMENT_MATCH", CheckStatus.WARNING, "MASS_BALANCE", CheckStatus.PASSED))
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void eachPlantedFaultIsCaughtByTheRightCheck(String name, Consumer<List<ActivityData>> fault, CheckStatus overall,
                                                 Map<String, CheckStatus> expected) {
        List<ActivityData> acts = cleanYear();
        fault.accept(acts);
        ReconciliationContext ctx = Fixtures.context(acts, "100", Fixtures.textileNorms());
        ReconciliationReport report = ReconciliationReport.of(ctx.period().getId(), ctx.norms().industry(),
                checks.stream().map(c -> c.run(ctx)).toList());

        Map<String, CheckStatus> actual = new LinkedHashMap<>();
        report.checks().forEach(c -> actual.put(c.code(), c.status()));
        assertThat(actual).as(name).containsAllEntriesOf(expected);
        assertThat(report.status()).as(name).isEqualTo(overall);
    }
}
