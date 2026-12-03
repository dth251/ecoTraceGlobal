package com.ecotrace.reconciliation;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.reconciliation.check.MassBalanceCheck;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static com.ecotrace.reconciliation.Fixtures.activity;
import static com.ecotrace.reconciliation.Fixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

/** B3: 100 t sản phẩm, hao hụt 15% → cần khoảng 117,6 t nguyên liệu. Cảnh báo khi lệch > 15%, sai khi lệch > 40%. */
class MassBalanceCheckTest {

    private final MassBalanceCheck check = new MassBalanceCheck(new UnitConverter());
    private static final LocalDate MARCH = LocalDate.of(2026, 3, 10);

    private static CheckResult runWithInputTonnes(MassBalanceCheck check, String tonnes) {
        return check.run(context(List.of(
                activity(ActivityCategory.PURCHASED_MATERIAL, "COTTON", tonnes, "t", MARCH),
                activity(ActivityCategory.ELECTRICITY, "GRID", "1000", "kWh", MARCH)), "100", Fixtures.textileNorms()));
    }

    @Test
    void passesWhenInputMatchesOutputPlusLoss() {
        CheckResult r = runWithInputTonnes(check, "120");
        assertThat(r.status()).isEqualTo(CheckStatus.PASSED);
        assertThat(r.expected()).isEqualByComparingTo("117647.06");
        assertThat(r.actual()).isEqualByComparingTo("120000.00");
        assertThat(r.unit()).isEqualTo("kg");
    }

    @Test
    void warnsWhenInputIsModeratelyOff() {
        // 150 t so với 117,6 t cần: lệch khoảng 27,5%
        assertThat(runWithInputTonnes(check, "150").status()).isEqualTo(CheckStatus.WARNING);
    }

    @Test
    void failsWhenInputIsFarOff() {
        // Nhập thừa số 0: 1.200 t thay vì 120 t
        CheckResult r = runWithInputTonnes(check, "1200");
        assertThat(r.status()).isEqualTo(CheckStatus.FAILED);
        assertThat(r.message()).contains("nhiều hơn");
        // Thiếu hóa đơn: chỉ 50 t
        assertThat(runWithInputTonnes(check, "50").status()).isEqualTo(CheckStatus.FAILED);
    }

    @Test
    void skipsWithoutMaterialsOutputOrNorms() {
        var cotton = activity(ActivityCategory.PURCHASED_MATERIAL, "COTTON", "120", "t", MARCH);
        assertThat(check.run(context(List.of(), "100", Fixtures.textileNorms())).status()).isEqualTo(CheckStatus.SKIPPED);
        assertThat(check.run(context(List.of(cotton), null, Fixtures.textileNorms())).status()).isEqualTo(CheckStatus.SKIPPED);
        assertThat(check.run(context(List.of(cotton), "100", Fixtures.noNorms())).status()).isEqualTo(CheckStatus.SKIPPED);
    }

    @Test
    void addsUpMaterialsInDifferentMassUnits() {
        CheckResult r = check.run(context(List.of(
                activity(ActivityCategory.PURCHASED_MATERIAL, "COTTON", "100", "t", MARCH),
                activity(ActivityCategory.PURCHASED_MATERIAL, "POLYESTER", "18000", "kg", MARCH)), "100",
                Fixtures.textileNorms()));
        assertThat(r.actual()).isEqualByComparingTo("118000.00");
        assertThat(r.status()).isEqualTo(CheckStatus.PASSED);
    }
}
