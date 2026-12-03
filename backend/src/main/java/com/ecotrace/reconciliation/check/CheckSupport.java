package com.ecotrace.reconciliation.check;

import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.common.util.UnitConverter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Hàm dùng chung cho các kiểm tra đối chiếu. */
final class CheckSupport {

    static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private CheckSupport() {
    }

    /** Tổng số lượng quy về {@code unit}; bỏ qua dòng có đơn vị không quy đổi được. */
    static BigDecimal sum(Collection<ActivityData> activities, String unit, UnitConverter units) {
        BigDecimal total = BigDecimal.ZERO;
        for (ActivityData a : activities) {
            if (units.isSupported(a.getUnit()) && units.dimensionOf(a.getUnit()) == units.dimensionOf(unit)) {
                total = total.add(units.convert(a.getQuantity(), a.getUnit(), unit));
            }
        }
        return total;
    }

    static List<UUID> activityIds(Collection<ActivityData> activities) {
        return activities.stream().map(ActivityData::getId).filter(Objects::nonNull).distinct().toList();
    }

    static List<UUID> documentIds(Collection<ActivityData> activities) {
        return activities.stream().map(ActivityData::getSourceDocumentId).filter(Objects::nonNull).distinct().toList();
    }

    /** Chênh lệch (%) của actual so với expected, có dấu. */
    static BigDecimal deviationPct(BigDecimal actual, BigDecimal expected) {
        return actual.subtract(expected).multiply(HUNDRED).divide(expected, 2, RoundingMode.HALF_UP);
    }

    static BigDecimal round(BigDecimal v, int scale) {
        return v == null ? null : v.setScale(scale, RoundingMode.HALF_UP);
    }
}
