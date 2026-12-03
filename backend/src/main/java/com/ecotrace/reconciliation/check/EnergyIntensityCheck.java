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

/**
 * B4 – Điện năng trên mỗi tấn sản phẩm phải nằm trong khoảng định mức [min, max].
 * Ngoài khoảng thì WARNING; vượt max × hệ số (mặc định 2) hoặc dưới min ÷ hệ số thì FAILED
 * (thường do đọc sai số, thiếu hoặc trùng hóa đơn điện, hoặc sản lượng sai).
 */
@Component
@Order(20)
public class EnergyIntensityCheck implements ReconciliationCheck {

    public static final String CODE = "ENERGY_INTENSITY";

    private final UnitConverter units;

    public EnergyIntensityCheck(UnitConverter units) {
        this.units = units;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public CheckResult run(ReconciliationContext ctx) {
        List<ActivityData> electricity = ctx.activitiesOf(ActivityCategory.ELECTRICITY);
        if (electricity.isEmpty()) {
            return CheckResult.skipped(CODE, "Chưa có hóa đơn điện trong kỳ.", "No electricity bills in this period.");
        }
        if (ctx.productionTonnes() == null || ctx.productionTonnes().signum() <= 0) {
            return CheckResult.skipped(CODE, "Chưa nhập sản lượng theo khối lượng (tấn, kg) cho kỳ này.",
                    "Production output by mass (t, kg) has not been entered for this period.");
        }
        NormRange norm = ctx.norms().norm(NormMetric.ELECTRICITY_KWH_PER_T).orElse(null);
        if (norm == null) {
            return CheckResult.skipped(CODE, "Chưa khai báo ngành hoặc định mức điện trên mỗi tấn.",
                    "Industry or electricity-per-tonne norm has not been declared.");
        }

        BigDecimal kwh = CheckSupport.sum(electricity, "kWh", units);
        BigDecimal intensity = kwh.divide(ctx.productionTonnes(), MathContext.DECIMAL64);
        BigDecimal factor = ctx.norms().threshold(ThresholdKey.ENERGY_FAIL_FACTOR);
        BigDecimal failHigh = norm.max().multiply(factor);
        BigDecimal failLow = factor.signum() > 0 ? norm.min().divide(factor, MathContext.DECIMAL64) : BigDecimal.ZERO;

        CheckStatus status;
        if (intensity.compareTo(failHigh) > 0 || intensity.compareTo(failLow) < 0) status = CheckStatus.FAILED;
        else if (intensity.compareTo(norm.max()) > 0 || intensity.compareTo(norm.min()) < 0) status = CheckStatus.WARNING;
        else status = CheckStatus.PASSED;

        BigDecimal shown = CheckSupport.round(intensity, 1);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("electricityKwh", CheckSupport.round(kwh, 2));
        details.put("productionTonnes", ctx.productionTonnes());
        details.put("kwhPerTonne", shown);
        details.put("normMin", norm.min());
        details.put("normTypical", norm.typical());
        details.put("normMax", norm.max());
        details.put("normOrigin", norm.origin().name());
        details.put("normAssumption", norm.assumption());
        details.put("failFactor", factor);

        String range = norm.min().stripTrailingZeros().toPlainString() + "–" + norm.max().stripTrailingZeros().toPlainString();
        boolean high = intensity.compareTo(norm.max()) > 0;
        String message = switch (status) {
            case PASSED -> "Điện tiêu thụ %s kWh/tấn, nằm trong định mức %s kWh/tấn.".formatted(shown.toPlainString(), range);
            default -> "Điện tiêu thụ %s kWh/tấn, %s định mức %s kWh/tấn; kiểm tra hóa đơn điện (đọc sai số, thiếu, trùng) và sản lượng."
                    .formatted(shown.toPlainString(), high ? "cao hơn" : "thấp hơn", range);
        };
        String messageEn = switch (status) {
            case PASSED -> "Electricity use is %s kWh/t, within the %s kWh/t norm.".formatted(shown.toPlainString(), range);
            default -> "Electricity use is %s kWh/t, %s the %s kWh/t norm; check electricity bills (misread, missing, duplicate) and output."
                    .formatted(shown.toPlainString(), high ? "above" : "below", range);
        };
        return new CheckResult(CODE, status, message, messageEn, norm.typical(), shown, "kWh/t", details,
                CheckSupport.activityIds(electricity), CheckSupport.documentIds(electricity));
    }
}
