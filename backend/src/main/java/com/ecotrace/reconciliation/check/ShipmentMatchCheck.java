package com.ecotrace.reconciliation.check;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.reconciliation.CheckResult;
import com.ecotrace.reconciliation.CheckStatus;
import com.ecotrace.reconciliation.ReconciliationCheck;
import com.ecotrace.reconciliation.ReconciliationContext;
import com.ecotrace.reconciliation.domain.ThresholdKey;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * B5 – Vận đơn chở nguyên liệu vào phải khớp với một hóa đơn nguyên liệu: khối lượng lệch không quá 5%
 * và ngày cách nhau không quá 30 ngày (ngưỡng theo bảng reconciliation_threshold).
 * <p>
 * Ghép theo cách tham lam: duyệt vận đơn theo ngày, mỗi vận đơn lấy hóa đơn chưa ghép có khối lượng gần nhất.
 * Vận đơn không ghép được thì WARNING (có thể thiếu hóa đơn nguyên liệu hoặc nhập sai khối lượng).
 * Hóa đơn không có vận đơn thì không báo, vì mua trong nước thường không có vận đơn.
 * Vận đơn hiện chưa có trường nhà cung cấp nên chưa so nhà cung cấp; phần AI ghép cặp (Hoàng) sẽ bổ sung.
 */
@Component
@Order(30)
public class ShipmentMatchCheck implements ReconciliationCheck {

    public static final String CODE = "SHIPMENT_MATCH";

    private final UnitConverter units;

    public ShipmentMatchCheck(UnitConverter units) {
        this.units = units;
    }

    @Override
    public String code() {
        return CODE;
    }

    /** Một cặp vận đơn – hóa đơn đã ghép. */
    public record Pair(ActivityData shipment, ActivityData material, BigDecimal weightDeviationPct, long daysApart) {
    }

    @Override
    public CheckResult run(ReconciliationContext ctx) {
        List<ActivityData> shipments = ctx.activitiesOf(ActivityCategory.UPSTREAM_TRANSPORT).stream()
                .filter(s -> weightKg(s) != null)
                .sorted(Comparator.comparing(ActivityData::getActivityDate))
                .toList();
        if (shipments.isEmpty()) {
            return CheckResult.skipped(CODE, "Không có vận đơn chở nguyên liệu vào (có ghi khối lượng) trong kỳ.",
                    "No inbound bills of lading with cargo weight in this period.");
        }
        List<ActivityData> materials = ctx.activitiesOf(ActivityCategory.PURCHASED_MATERIAL);
        BigDecimal tolerance = ctx.norms().threshold(ThresholdKey.SHIPMENT_WEIGHT_TOLERANCE_PCT);
        long window = ctx.norms().threshold(ThresholdKey.SHIPMENT_DATE_WINDOW_DAYS).longValue();

        List<Pair> pairs = match(shipments, materials, tolerance, window);
        Set<ActivityData> matched = new HashSet<>();
        pairs.forEach(p -> matched.add(p.shipment()));
        List<ActivityData> unmatched = shipments.stream().filter(s -> !matched.contains(s)).toList();

        CheckStatus status = unmatched.isEmpty() ? CheckStatus.PASSED : CheckStatus.WARNING;
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("shipments", shipments.size());
        details.put("matched", pairs.size());
        details.put("unmatched", unmatched.size());
        details.put("weightTolerancePct", tolerance);
        details.put("dateWindowDays", window);
        details.put("pairs", pairs.stream().map(p -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("shipmentActivityId", p.shipment().getId());
            m.put("materialActivityId", p.material().getId());
            m.put("shipmentDocumentId", p.shipment().getSourceDocumentId());
            m.put("materialDocumentId", p.material().getSourceDocumentId());
            m.put("weightDeviationPct", p.weightDeviationPct());
            m.put("daysApart", p.daysApart());
            return m;
        }).toList());
        details.put("unmatchedShipmentIds", CheckSupport.activityIds(unmatched));

        String message = unmatched.isEmpty()
                ? "Tất cả %d vận đơn đều khớp với hóa đơn nguyên liệu.".formatted(shipments.size())
                : "%d/%d vận đơn không khớp hóa đơn nguyên liệu nào (khối lượng lệch quá %s%% hoặc cách quá %d ngày); kiểm tra hóa đơn còn thiếu hoặc khối lượng nhập sai."
                .formatted(unmatched.size(), shipments.size(), tolerance.stripTrailingZeros().toPlainString(), window);
        String messageEn = unmatched.isEmpty()
                ? "All %d bills of lading match a material invoice.".formatted(shipments.size())
                : "%d of %d bills of lading match no material invoice (weight off by more than %s%% or more than %d days apart); check for missing invoices or wrong weights."
                .formatted(unmatched.size(), shipments.size(), tolerance.stripTrailingZeros().toPlainString(), window);

        List<ActivityData> related = new ArrayList<>(unmatched.isEmpty() ? shipments : unmatched);
        return new CheckResult(CODE, status, message, messageEn, BigDecimal.valueOf(shipments.size()),
                BigDecimal.valueOf(pairs.size()), null, details, CheckSupport.activityIds(related),
                CheckSupport.documentIds(related));
    }

    List<Pair> match(List<ActivityData> shipments, List<ActivityData> materials, BigDecimal tolerancePct, long windowDays) {
        Set<ActivityData> used = new HashSet<>();
        List<Pair> pairs = new ArrayList<>();
        for (ActivityData s : shipments) {
            BigDecimal shipped = weightKg(s);
            Pair best = null;
            for (ActivityData m : materials) {
                if (used.contains(m)) continue;
                long days = Math.abs(ChronoUnit.DAYS.between(s.getActivityDate(), m.getActivityDate()));
                if (days > windowDays) continue;
                BigDecimal invoiced = CheckSupport.sum(List.of(m), "kg", units);
                if (invoiced.signum() <= 0) continue;
                BigDecimal deviation = CheckSupport.deviationPct(shipped, invoiced).abs();
                if (deviation.compareTo(tolerancePct) > 0) continue;
                if (best == null || deviation.compareTo(best.weightDeviationPct()) < 0
                        || (deviation.compareTo(best.weightDeviationPct()) == 0 && days < best.daysApart())) {
                    best = new Pair(s, m, deviation, days);
                }
            }
            if (best != null) {
                used.add(best.material());
                pairs.add(best);
            }
        }
        return pairs;
    }

    /** Khối lượng hàng trên vận đơn (kg), lấy từ form nhập liệu đã lưu trong metadata; null nếu không có. */
    @SuppressWarnings("unchecked")
    static BigDecimal weightKg(ActivityData shipment) {
        Map<String, Object> meta = shipment.getMetadata();
        if (meta == null) return null;
        Object form = meta.get("form");
        Object raw = form instanceof Map<?, ?> f ? ((Map<String, Object>) f).get("weightKg") : meta.get("weightKg");
        if (raw == null) return null;
        try {
            BigDecimal w = new BigDecimal(raw.toString().trim());
            return w.signum() > 0 ? w : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
