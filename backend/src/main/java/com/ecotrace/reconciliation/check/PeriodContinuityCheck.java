package com.ecotrace.reconciliation.check;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.reconciliation.CheckResult;
import com.ecotrace.reconciliation.CheckStatus;
import com.ecotrace.reconciliation.ReconciliationCheck;
import com.ecotrace.reconciliation.ReconciliationContext;
import com.ecotrace.validation.DuplicateChecker;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * B6 – Kiểm tra liên tục theo thời gian trong kỳ:
 * <ul>
 *   <li>Tháng thiếu hóa đơn điện (chỉ xét tới tháng hiện tại nếu kỳ chưa kết thúc): WARNING.</li>
 *   <li>Hai hóa đơn điện cùng tháng với số kWh khác nhau: WARNING (có thể là 2 đồng hồ, cần xác nhận).</li>
 *   <li>Hoạt động trùng hẳn nhau (cùng hạng mục, loại, ngày, số lượng): FAILED vì gần như chắc chắn nhập hai lần.</li>
 * </ul>
 */
@Component
@Order(40)
public class PeriodContinuityCheck implements ReconciliationCheck {

    public static final String CODE = "PERIOD_CONTINUITY";

    private final Clock clock;

    public PeriodContinuityCheck() {
        this(Clock.systemDefaultZone());
    }

    PeriodContinuityCheck(Clock clock) {
        this.clock = clock;
    }

    /** Dùng trong test để cố định "hôm nay". */
    public static PeriodContinuityCheck withClock(Clock clock) {
        return new PeriodContinuityCheck(clock);
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public CheckResult run(ReconciliationContext ctx) {
        if (ctx.activities().isEmpty()) {
            return CheckResult.skipped(CODE, "Kỳ này chưa có dữ liệu hoạt động.", "No activity data in this period.");
        }
        YearMonth first = YearMonth.from(ctx.period().getStartDate());
        YearMonth last = YearMonth.from(ctx.period().getEndDate());
        YearMonth now = YearMonth.from(LocalDate.now(clock));
        if (now.isBefore(last)) last = now;

        List<ActivityData> electricity = ctx.activitiesOf(ActivityCategory.ELECTRICITY);
        Map<YearMonth, List<ActivityData>> billsByMonth = new TreeMap<>(electricity.stream()
                .collect(Collectors.groupingBy(a -> YearMonth.from(a.getActivityDate()))));
        List<String> missingMonths = missingElectricityMonths(first, last, billsByMonth.keySet());

        List<List<ActivityData>> duplicates = DuplicateChecker.duplicateGroups(ctx.activities());
        Set<ActivityData> duplicated = duplicates.stream().flatMap(List::stream).collect(Collectors.toSet());
        List<String> multiBillMonths = new ArrayList<>();
        List<ActivityData> multiBills = new ArrayList<>();
        billsByMonth.forEach((month, bills) -> {
            List<ActivityData> distinct = bills.stream().filter(b -> !duplicated.contains(b)).toList();
            if (bills.size() > 1 && distinct.size() > 1) {
                multiBillMonths.add(month.toString());
                multiBills.addAll(bills);
            }
        });

        CheckStatus status = !duplicates.isEmpty() ? CheckStatus.FAILED
                : !missingMonths.isEmpty() || !multiBillMonths.isEmpty() ? CheckStatus.WARNING
                : CheckStatus.PASSED;

        int monthsChecked = first.isAfter(last) ? 0 : (int) first.until(last, java.time.temporal.ChronoUnit.MONTHS) + 1;
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("monthsChecked", monthsChecked);
        details.put("missingElectricityMonths", missingMonths);
        details.put("monthsWithSeveralElectricityBills", multiBillMonths);
        details.put("duplicateGroups", duplicates.stream().map(CheckSupport::activityIds).toList());

        List<String> parts = new ArrayList<>();
        List<String> partsEn = new ArrayList<>();
        if (!duplicates.isEmpty()) {
            parts.add("%d nhóm dữ liệu bị nhập trùng (cùng loại, ngày, số lượng)".formatted(duplicates.size()));
            partsEn.add("%d groups of duplicated entries (same type, date, quantity)".formatted(duplicates.size()));
        }
        if (!missingMonths.isEmpty()) {
            parts.add("thiếu hóa đơn điện tháng " + String.join(", ", missingMonths));
            partsEn.add("missing electricity bills for " + String.join(", ", missingMonths));
        }
        if (!multiBillMonths.isEmpty()) {
            parts.add("có nhiều hóa đơn điện khác nhau trong tháng " + String.join(", ", multiBillMonths)
                    + " (xác nhận có phải nhiều đồng hồ)");
            partsEn.add("several different electricity bills in " + String.join(", ", multiBillMonths)
                    + " (confirm whether there are several meters)");
        }
        String message = parts.isEmpty()
                ? "Dữ liệu liên tục: đủ hóa đơn điện %d tháng, không có dữ liệu trùng.".formatted(monthsChecked)
                : capitalize(String.join("; ", parts)) + ".";
        String messageEn = partsEn.isEmpty()
                ? "Data is continuous: electricity bills for all %d months, no duplicates.".formatted(monthsChecked)
                : capitalize(String.join("; ", partsEn)) + ".";

        List<ActivityData> related = new ArrayList<>(duplicated);
        related.addAll(multiBills);
        return new CheckResult(CODE, status, message, messageEn, BigDecimal.valueOf(monthsChecked),
                BigDecimal.valueOf(monthsChecked - missingMonths.size()), "months", details,
                CheckSupport.activityIds(related), CheckSupport.documentIds(related));
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public static List<String> missingElectricityMonths(YearMonth first, YearMonth last, Set<YearMonth> billed) {
        List<String> missing = new ArrayList<>();
        for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
            if (!billed.contains(month)) missing.add(month.toString());
            if (month.equals(last)) break;
        }
        return missing;
    }
}
