package com.ecotrace.reconciliation.check;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.organization.domain.NormMetric;
import com.ecotrace.reconciliation.CheckResult;
import com.ecotrace.reconciliation.CheckStatus;
import com.ecotrace.reconciliation.EffectiveNorms.NormRange;
import com.ecotrace.reconciliation.ReconciliationCheck;
import com.ecotrace.reconciliation.ReconciliationContext;
import com.ecotrace.reconciliation.domain.ThresholdKey;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * B3 – Cân bằng vật chất: nguyên liệu mua vào ≈ sản lượng ÷ (1 − tỷ lệ hao hụt).
 * Lệch quá ngưỡng cảnh báo thì WARNING, quá ngưỡng sai thì FAILED.
 * Lưu ý: nguyên liệu mua trong kỳ có thể khác lượng dùng do tồn kho, nên ngưỡng cảnh báo khá rộng.
 */
@Component
@Order(10)
public class MassBalanceCheck implements ReconciliationCheck {

    public static final String CODE = "MASS_BALANCE";

    private final UnitConverter units;

    public MassBalanceCheck(UnitConverter units) {
        this.units = units;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public CheckResult run(ReconciliationContext ctx) {
        List<ActivityData> materials = ctx.activitiesOf(ActivityCategory.PURCHASED_MATERIAL);
        if (materials.isEmpty()) {
            return CheckResult.skipped(CODE, "Chưa có hóa đơn nguyên liệu trong kỳ.",
                    "No material invoices in this period.");
        }
        if (ctx.productionTonnes() == null || ctx.productionTonnes().signum() <= 0) {
            return CheckResult.skipped(CODE, "Chưa nhập sản lượng theo khối lượng (tấn, kg) cho kỳ này.",
                    "Production output by mass (t, kg) has not been entered for this period.");
        }
        NormRange loss = ctx.norms().norm(NormMetric.MATERIAL_LOSS_PCT).orElse(null);
        if (loss == null) {
            return CheckResult.skipped(CODE, "Chưa khai báo ngành hoặc tỷ lệ hao hụt nguyên liệu.",
                    "Industry or material loss rate has not been declared.");
        }

        BigDecimal inputKg = CheckSupport.sum(materials, "kg", units);
        BigDecimal outputKg = ctx.productionTonnes().multiply(BigDecimal.valueOf(1000));
        BigDecimal yield = BigDecimal.ONE.subtract(loss.typical().divide(CheckSupport.HUNDRED, MathContext.DECIMAL64));
        BigDecimal expectedKg = outputKg.divide(yield, MathContext.DECIMAL64);
        BigDecimal deviation = CheckSupport.deviationPct(inputKg, expectedKg);

        BigDecimal warnAt = ctx.norms().threshold(ThresholdKey.MASS_BALANCE_TOLERANCE_PCT);
        BigDecimal failAt = ctx.norms().threshold(ThresholdKey.MASS_BALANCE_FAIL_PCT);
        BigDecimal abs = deviation.abs();
        CheckStatus status = abs.compareTo(warnAt) <= 0 ? CheckStatus.PASSED
                : abs.compareTo(failAt) <= 0 ? CheckStatus.WARNING
                : CheckStatus.FAILED;

        Map<String, BigDecimal> byMaterial = new TreeMap<>();
        for (ActivityData a : materials) {
            byMaterial.merge(String.valueOf(a.getSubCategory()), CheckSupport.sum(List.of(a), "kg", units), BigDecimal::add);
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("inputKg", CheckSupport.round(inputKg, 2));
        details.put("outputKg", CheckSupport.round(outputKg, 2));
        details.put("lossPct", loss.typical());
        details.put("lossOrigin", loss.origin().name());
        details.put("deviationPct", deviation);
        details.put("warnThresholdPct", warnAt);
        details.put("failThresholdPct", failAt);
        details.put("inputKgByMaterial", byMaterial);

        String direction = deviation.signum() >= 0 ? "nhiều hơn" : "ít hơn";
        String directionEn = deviation.signum() >= 0 ? "more" : "less";
        String message = status == CheckStatus.PASSED
                ? "Nguyên liệu mua vào khớp với sản lượng (lệch %s%%).".formatted(deviation.toPlainString())
                : "Nguyên liệu mua vào %s %s%% so với mức cần cho sản lượng đã khai; kiểm tra hóa đơn thiếu hoặc nhập trùng, sản lượng, hoặc tồn kho."
                .formatted(direction, abs.toPlainString());
        String messageEn = status == CheckStatus.PASSED
                ? "Purchased materials match production output (%s%% deviation).".formatted(deviation.toPlainString())
                : "Purchased materials are %s%% %s than needed for the declared output; check for missing or duplicate invoices, output figures or inventory."
                .formatted(abs.toPlainString(), directionEn);

        return new CheckResult(CODE, status, message, messageEn, CheckSupport.round(expectedKg, 2),
                CheckSupport.round(inputKg, 2), "kg", details, CheckSupport.activityIds(materials),
                CheckSupport.documentIds(materials));
    }
}
