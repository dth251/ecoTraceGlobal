package com.ecotrace.reconciliation;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.organization.domain.Industry;
import com.ecotrace.organization.domain.NormMetric;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.reconciliation.EffectiveNorms.NormRange;
import com.ecotrace.reconciliation.EffectiveNorms.Origin;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Dữ liệu dựng sẵn cho unit test của các kiểm tra đối chiếu (B10). */
public final class Fixtures {

    public static final UUID ORG = UUID.randomUUID();
    public static final UUID FACILITY = UUID.randomUUID();

    private Fixtures() {
    }

    /** Kỳ báo cáo cả năm 2026. */
    public static ReportingPeriod year2026() {
        return new ReportingPeriod(ORG, FACILITY, "2026", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));
    }

    public static ActivityData activity(ActivityCategory category, String subCategory, String quantity, String unit,
                                        LocalDate date) {
        ActivityData activity = new ActivityData(ORG, UUID.randomUUID(), FACILITY, ActivityData.EntryMethod.MANUAL, category, subCategory,
                new BigDecimal(quantity), unit, date);
        ReflectionTestUtils.setField(activity, "id", UUID.randomUUID());
        return activity;
    }

    public static ActivityData activity(ActivityCategory category, String subCategory, String quantity, String unit,
                                        LocalDate date, Map<String, Object> metadata) {
        return activity(category, subCategory, quantity, unit, date).withEvidence(null, null, metadata);
    }

    /** Định mức ngành dệt may tham khảo: hao hụt 15% (5–25), điện 2000 kWh/t (500–5000). */
    public static EffectiveNorms textileNorms() {
        Map<NormMetric, NormRange> norms = new EnumMap<>(NormMetric.class);
        norms.put(NormMetric.MATERIAL_LOSS_PCT, new NormRange(new BigDecimal("5"), new BigDecimal("15"),
                new BigDecimal("25"), "%", Origin.INDUSTRY_DEFAULT, "test", true));
        norms.put(NormMetric.ELECTRICITY_KWH_PER_T, new NormRange(new BigDecimal("500"), new BigDecimal("2000"),
                new BigDecimal("5000"), "kWh/t", Origin.INDUSTRY_DEFAULT, "test", true));
        return new EffectiveNorms(Industry.TEXTILE, norms, Map.of());
    }

    public static EffectiveNorms noNorms() {
        return new EffectiveNorms(null, Map.of(), Map.of());
    }

    public static ReconciliationContext context(List<ActivityData> activities, String productionTonnes,
                                                EffectiveNorms norms) {
        return new ReconciliationContext(ORG, year2026(), activities,
                productionTonnes != null ? new BigDecimal(productionTonnes) : null, norms);
    }
}
