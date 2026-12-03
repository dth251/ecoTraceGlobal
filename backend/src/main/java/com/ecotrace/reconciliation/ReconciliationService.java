package com.ecotrace.reconciliation;

import com.ecotrace.activity.ActivityRepository;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.product.ProductionOutputRepository;
import com.ecotrace.product.domain.ProductionOutput;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Chạy các kiểm tra đối chiếu chéo cho một kỳ. Tính lại mỗi lần gọi (không lưu kết quả)
 * nên luôn phản ánh dữ liệu mới nhất.
 */
@Service
public class ReconciliationService {

    private final ActivityRepository activities;
    private final ProductionOutputRepository outputs;
    private final NormService normService;
    private final UnitConverter units;
    private final ObjectProvider<ReconciliationCheck> checks;

    public ReconciliationService(ActivityRepository activities, ProductionOutputRepository outputs,
                                 NormService normService, UnitConverter units, ObjectProvider<ReconciliationCheck> checks) {
        this.activities = activities;
        this.outputs = outputs;
        this.normService = normService;
        this.units = units;
        this.checks = checks;
    }

    /** Chạy toàn bộ kiểm tra cho kỳ đã thuộc về {@code organizationId} (phía gọi chịu trách nhiệm kiểm tra quyền). */
    @Transactional(readOnly = true)
    public ReconciliationReport run(UUID organizationId, ReportingPeriod period) {
        ReconciliationContext ctx = context(organizationId, period);
        List<CheckResult> results = checks.orderedStream().map(c -> c.run(ctx)).toList();
        return ReconciliationReport.of(period.getId(), ctx.norms().industry(), results);
    }

    ReconciliationContext context(UUID organizationId, ReportingPeriod period) {
        List<ActivityData> acts = activities.findAllByOrganizationIdAndPeriodIdOrderByActivityDateDesc(
                organizationId, period.getId());
        return new ReconciliationContext(organizationId, period, acts,
                productionTonnes(outputs.findAllByPeriodId(period.getId())), normService.effectiveNorms(organizationId));
    }

    /** Tổng sản lượng quy về tấn; null nếu chưa có sản lượng hoặc có dòng không quy đổi được (ví dụ tính theo cái). */
    BigDecimal productionTonnes(List<ProductionOutput> list) {
        if (list.isEmpty()) return null;
        BigDecimal total = BigDecimal.ZERO;
        for (ProductionOutput o : list) {
            if (!units.isSupported(o.getUnit()) || units.dimensionOf(o.getUnit()) != UnitConverter.Dimension.MASS) {
                return null;
            }
            total = total.add(units.convert(o.getQuantity(), o.getUnit(), "t"));
        }
        return total;
    }
}
