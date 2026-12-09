package com.ecotrace.reconciliation.check;

import com.ecotrace.activity.ActivityRepository;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.ai.AiServiceClient;
import com.ecotrace.ai.dto.AiDtos.AnomalyActivity;
import com.ecotrace.ai.dto.AiDtos.AnomalyItem;
import com.ecotrace.ai.dto.AiDtos.AnomalyProduction;
import com.ecotrace.ai.dto.AiDtos.AnomalyRequest;
import com.ecotrace.ai.dto.AiDtos.AnomalyResponse;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.repository.ReportingPeriodRepository;
import com.ecotrace.product.ProductionOutputRepository;
import com.ecotrace.product.domain.ProductionOutput;
import com.ecotrace.reconciliation.CheckResult;
import com.ecotrace.reconciliation.CheckStatus;
import com.ecotrace.reconciliation.ReconciliationCheck;
import com.ecotrace.reconciliation.ReconciliationContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * M2 – Bất thường theo tháng so với lịch sử của chính doanh nghiệp (tối đa 24 tháng trước kỳ): tháng tăng/giảm đột
 * biến, tỷ lệ điện/nguyên liệu lệch, điện trên mỗi tấn lệch các kỳ trước, chứng từ gần như trùng nhau.
 * Phần thống kê chạy ở AI service ({@code POST /ai/anomalies}).
 *
 * <p>Chỉ trả WARNING (cần người xem lại), không bao giờ FAILED: đây là phán đoán thống kê, không chặn cấp hộ chiếu.
 * Thiếu lịch sử hoặc AI service không phản hồi thì SKIPPED.
 */
@Component
@Order(50)
public class AnomalyCheck implements ReconciliationCheck {

    public static final String CODE = "ANOMALY_DETECTION";
    /** Cần ít nhất chừng này tháng có dữ liệu thì mới so được với lịch sử (khớp MIN_MONTHS + 1 ở AI service). */
    static final int MIN_MONTHS = 7;
    static final int HISTORY_MONTHS = 24;
    private static final int MESSAGES_SHOWN = 3;

    private static final Logger log = LoggerFactory.getLogger(AnomalyCheck.class);

    private final ActivityRepository activities;
    private final ReportingPeriodRepository periods;
    private final ProductionOutputRepository outputs;
    private final UnitConverter units;
    private final AiServiceClient ai;

    public AnomalyCheck(ActivityRepository activities, ReportingPeriodRepository periods,
                        ProductionOutputRepository outputs, UnitConverter units, AiServiceClient ai) {
        this.activities = activities;
        this.periods = periods;
        this.outputs = outputs;
        this.units = units;
        this.ai = ai;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public CheckResult run(ReconciliationContext ctx) {
        ReportingPeriod period = ctx.period();
        LocalDate from = period.getStartDate().minusMonths(HISTORY_MONTHS);
        List<ActivityData> history = activities
                .findAllByOrganizationIdAndActivityDateBetweenOrderByActivityDateAsc(
                        ctx.organizationId(), from, period.getEndDate())
                .stream()
                .filter(a -> period.getFacilityId() == null || Objects.equals(a.getFacilityId(), period.getFacilityId()))
                .toList();
        Set<YearMonth> months = new HashSet<>();
        history.forEach(a -> months.add(YearMonth.from(a.getActivityDate())));
        if (months.size() < MIN_MONTHS) {
            return CheckResult.skipped(CODE,
                    "Chưa đủ lịch sử để so sánh (có %d tháng dữ liệu, cần ít nhất %d).".formatted(months.size(), MIN_MONTHS),
                    "Not enough history to compare (%d months of data, at least %d needed).".formatted(months.size(), MIN_MONTHS));
        }

        AnomalyResponse res;
        try {
            res = ai.detectAnomalies(request(ctx, history));
        } catch (Exception e) {
            log.warn("AI service không phản hồi khi phát hiện bất thường: {}", e.getMessage());
            return CheckResult.skipped(CODE, "Dịch vụ AI chưa sẵn sàng, chưa kiểm tra được bất thường theo tháng.",
                    "AI service is unavailable; monthly anomalies were not checked.");
        }
        if (res == null) {
            return CheckResult.skipped(CODE, "Dịch vụ AI không trả kết quả.", "AI service returned no result.");
        }

        List<AnomalyItem> found = res.anomalies() != null ? res.anomalies() : List.of();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("monthsAnalyzed", res.monthsAnalyzed());
        details.put("seriesAnalyzed", res.seriesAnalyzed());
        details.put("methods", res.methods());
        details.put("anomalies", found);

        Set<String> ids = new HashSet<>();
        found.forEach(a -> ids.addAll(a.activityIds() != null ? a.activityIds() : List.of()));
        List<ActivityData> related = history.stream().filter(a -> ids.contains(String.valueOf(a.getId()))).toList();

        if (found.isEmpty()) {
            return new CheckResult(CODE, CheckStatus.PASSED,
                    "Không thấy bất thường so với %d tháng dữ liệu của doanh nghiệp.".formatted(res.monthsAnalyzed()),
                    "No anomalies compared with %d months of the company's data.".formatted(res.monthsAnalyzed()),
                    BigDecimal.ZERO, BigDecimal.ZERO, "anomalies", details, List.of(), List.of());
        }
        String more = found.size() > MESSAGES_SHOWN ? " …" : "";
        String message = "Phát hiện %d điểm bất thường cần xem lại: %s%s".formatted(found.size(),
                String.join(" ", found.stream().limit(MESSAGES_SHOWN).map(AnomalyItem::message).toList()), more);
        String messageEn = "Found %d anomalies to review: %s%s".formatted(found.size(),
                String.join(" ", found.stream().limit(MESSAGES_SHOWN).map(AnomalyItem::messageEn).toList()), more);
        return new CheckResult(CODE, CheckStatus.WARNING, message, messageEn, BigDecimal.ZERO,
                BigDecimal.valueOf(found.size()), "anomalies", details,
                CheckSupport.activityIds(related), CheckSupport.documentIds(related));
    }

    AnomalyRequest request(ReconciliationContext ctx, List<ActivityData> history) {
        List<AnomalyActivity> acts = history.stream()
                .filter(a -> a.getQuantity() != null && a.getActivityDate() != null)
                .map(this::toStandardUnit)
                .toList();
        return new AnomalyRequest(ctx.period().getStartDate().toString(), ctx.period().getEndDate().toString(),
                acts, production(ctx), "vi");
    }

    /** Quy về đơn vị chuẩn của hạng mục (vd. MWh → kWh) để cộng theo tháng; không quy đổi được thì giữ nguyên. */
    private AnomalyActivity toStandardUnit(ActivityData a) {
        String target = a.getCategory().getStandardUnit();
        BigDecimal qty = a.getQuantity();
        String unit = a.getUnit();
        if (unit != null && !unit.equals(target) && units.isSupported(unit) && units.isSupported(target)
                && units.dimensionOf(unit) == units.dimensionOf(target)) {
            qty = units.convert(qty, unit, target);
            unit = target;
        }
        return new AnomalyActivity(String.valueOf(a.getId()), a.getCategory().name(), a.getSubCategory(),
                qty.doubleValue(), unit, a.getActivityDate().toString());
    }

    /** Sản lượng (tấn) của các kỳ cùng nhà máy, để AI service so điện/tấn với các kỳ trước. */
    private List<AnomalyProduction> production(ReconciliationContext ctx) {
        ReportingPeriod current = ctx.period();
        List<AnomalyProduction> list = new ArrayList<>();
        for (ReportingPeriod p : periods.findAllByOrganizationIdOrderByStartDateDesc(ctx.organizationId())) {
            if (!Objects.equals(p.getFacilityId(), current.getFacilityId())
                    || p.getEndDate().isBefore(current.getStartDate().minusMonths(HISTORY_MONTHS))) {
                continue;
            }
            BigDecimal tonnes = tonnes(outputs.findAllByPeriodId(p.getId()));
            if (tonnes != null && tonnes.signum() > 0) {
                list.add(new AnomalyProduction(p.getStartDate().toString(), p.getEndDate().toString(), tonnes.doubleValue()));
            }
        }
        return list;
    }

    private BigDecimal tonnes(List<ProductionOutput> list) {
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
