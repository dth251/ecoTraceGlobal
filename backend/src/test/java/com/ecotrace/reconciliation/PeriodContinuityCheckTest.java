package com.ecotrace.reconciliation;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.reconciliation.check.PeriodContinuityCheck;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static com.ecotrace.reconciliation.Fixtures.activity;
import static com.ecotrace.reconciliation.Fixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

/** B6: kỳ 2026, "hôm nay" cố định là 15/06/2026 nên chỉ xét tháng 1–6. */
class PeriodContinuityCheckTest {

    private final PeriodContinuityCheck check = PeriodContinuityCheck.withClock(
            Clock.fixed(LocalDate.of(2026, 6, 15).atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC));

    private static List<ActivityData> billsFor(int... months) {
        List<ActivityData> list = new ArrayList<>();
        for (int m : months) {
            list.add(activity(ActivityCategory.ELECTRICITY, "GRID", String.valueOf(10000 + m), "kWh", LocalDate.of(2026, m, 28)));
        }
        return list;
    }

    private CheckResult run(List<ActivityData> acts) {
        return check.run(context(acts, "100", Fixtures.textileNorms()));
    }

    @Test
    void passesWithOneBillPerMonthSoFar() {
        CheckResult r = run(billsFor(1, 2, 3, 4, 5, 6));
        assertThat(r.status()).isEqualTo(CheckStatus.PASSED);
        assertThat(r.details()).containsEntry("monthsChecked", 6);
    }

    @Test
    void warnsAboutMissingMonths() {
        CheckResult r = run(billsFor(1, 2, 4, 6));
        assertThat(r.status()).isEqualTo(CheckStatus.WARNING);
        assertThat(r.details().get("missingElectricityMonths")).isEqualTo(List.of("2026-03", "2026-05"));
        assertThat(r.message()).contains("2026-03");
    }

    @Test
    void warnsWhenAMonthHasTwoDifferentBills() {
        List<ActivityData> acts = new ArrayList<>(billsFor(1, 2, 3, 4, 5, 6));
        acts.add(activity(ActivityCategory.ELECTRICITY, "GRID", "777", "kWh", LocalDate.of(2026, 4, 10)));
        CheckResult r = run(acts);
        assertThat(r.status()).isEqualTo(CheckStatus.WARNING);
        assertThat(r.details().get("monthsWithSeveralElectricityBills")).isEqualTo(List.of("2026-04"));
    }

    @Test
    void failsOnTheSameDocumentEnteredTwice() {
        List<ActivityData> acts = new ArrayList<>(billsFor(1, 2, 3, 4, 5, 6));
        acts.add(activity(ActivityCategory.ELECTRICITY, "GRID", "10003", "kWh", LocalDate.of(2026, 3, 28)));
        acts.add(activity(ActivityCategory.STATIONARY_FUEL, "DIESEL", "500", "litre", LocalDate.of(2026, 2, 2)));
        acts.add(activity(ActivityCategory.STATIONARY_FUEL, "DIESEL", "500.00", "litre", LocalDate.of(2026, 2, 2)));
        CheckResult r = run(acts);
        assertThat(r.status()).isEqualTo(CheckStatus.FAILED);
        assertThat((List<?>) r.details().get("duplicateGroups")).hasSize(2);
        // Hai hóa đơn điện trùng hẳn nhau không bị tính thêm là "nhiều hóa đơn trong tháng"
        assertThat((List<?>) r.details().get("monthsWithSeveralElectricityBills")).isEmpty();
    }

    @Test
    void skipsAnEmptyPeriod() {
        assertThat(run(List.of()).status()).isEqualTo(CheckStatus.SKIPPED);
    }
}
