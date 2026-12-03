package com.ecotrace.reconciliation;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.reconciliation.check.EnergyIntensityCheck;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static com.ecotrace.reconciliation.Fixtures.activity;
import static com.ecotrace.reconciliation.Fixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

/** B4: định mức dệt may 500–5000 kWh/t; ngoài khoảng cảnh báo, gấp 2 lần giới hạn thì sai. Sản lượng 100 t. */
class EnergyIntensityCheckTest {

    private final EnergyIntensityCheck check = new EnergyIntensityCheck(new UnitConverter());

    private CheckResult runWithKwh(String... monthlyKwh) {
        var acts = new java.util.ArrayList<com.ecotrace.activity.domain.ActivityData>();
        for (int i = 0; i < monthlyKwh.length; i++) {
            acts.add(activity(ActivityCategory.ELECTRICITY, "GRID", monthlyKwh[i], "kWh", LocalDate.of(2026, i + 1, 28)));
        }
        return check.run(context(acts, "100", Fixtures.textileNorms()));
    }

    @Test
    void passesInsideTheNorm() {
        CheckResult r = runWithKwh("100000", "100000");   // 2.000 kWh/t
        assertThat(r.status()).isEqualTo(CheckStatus.PASSED);
        assertThat(r.actual()).isEqualByComparingTo("2000.0");
        assertThat(r.unit()).isEqualTo("kWh/t");
    }

    @Test
    void warnsJustOutsideTheNorm() {
        assertThat(runWithKwh("700000").status()).isEqualTo(CheckStatus.WARNING);   // 7.000 kWh/t > 5.000
        assertThat(runWithKwh("40000").status()).isEqualTo(CheckStatus.WARNING);    // 400 kWh/t < 500
    }

    @Test
    void failsOnAnExtraZeroOrMissingBills() {
        CheckResult extraZero = runWithKwh("1000000", "100000");                     // 11.000 kWh/t > 2 × 5.000
        assertThat(extraZero.status()).isEqualTo(CheckStatus.FAILED);
        assertThat(extraZero.message()).contains("cao hơn");
        assertThat(runWithKwh("20000").status()).isEqualTo(CheckStatus.FAILED);     // 200 kWh/t < 500 ÷ 2
    }

    @Test
    void convertsMwhToKwh() {
        CheckResult r = check.run(context(List.of(activity(ActivityCategory.ELECTRICITY, "GRID", "200", "MWh",
                LocalDate.of(2026, 5, 1))), "100", Fixtures.textileNorms()));
        assertThat(r.actual()).isEqualByComparingTo("2000.0");
    }

    @Test
    void skipsWithoutBillsOutputOrNorm() {
        var bill = activity(ActivityCategory.ELECTRICITY, "GRID", "1000", "kWh", LocalDate.of(2026, 1, 1));
        assertThat(check.run(context(List.of(), "100", Fixtures.textileNorms())).status()).isEqualTo(CheckStatus.SKIPPED);
        assertThat(check.run(context(List.of(bill), null, Fixtures.textileNorms())).status()).isEqualTo(CheckStatus.SKIPPED);
        assertThat(check.run(context(List.of(bill), "100", Fixtures.noNorms())).status()).isEqualTo(CheckStatus.SKIPPED);
    }
}
