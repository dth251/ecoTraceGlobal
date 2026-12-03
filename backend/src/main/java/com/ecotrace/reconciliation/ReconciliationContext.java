package com.ecotrace.reconciliation;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.organization.domain.ReportingPeriod;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Dữ liệu một kỳ báo cáo đưa vào các kiểm tra.
 *
 * @param productionTonnes tổng sản lượng của kỳ quy về tấn; null khi chưa nhập sản lượng
 *                         hoặc có sản phẩm tính theo đơn vị không quy đổi được ra khối lượng
 */
public record ReconciliationContext(
        UUID organizationId,
        ReportingPeriod period,
        List<ActivityData> activities,
        BigDecimal productionTonnes,
        EffectiveNorms norms) {

    public List<ActivityData> activitiesOf(ActivityCategory category) {
        return activities.stream().filter(a -> a.getCategory() == category).toList();
    }
}
