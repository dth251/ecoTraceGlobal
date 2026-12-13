package com.ecotrace.optimizer.plan;

import com.ecotrace.common.exception.ApiException;
import com.ecotrace.optimizer.option.AbatementOptionDto;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccBar;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccCurve;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccStatus;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanItem;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanTotals;
import com.ecotrace.optimizer.plan.PlannerInputs.Candidate;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class PlanMacc {
    private static final BigDecimal JS_SAFE_INTEGER = BigDecimal.valueOf(9_007_199_254_740_991L);

    private PlanMacc() {}

    private record Entry(PlanItem item, AbatementOptionDto option) {}

    static MaccCurve build(List<Candidate> candidates, List<PlanItem> items, PlanTotals totals) {
        if (totals == null || totals.annualReductionKg() == null) throw PlannerClient.invalidResponse();

        Map<String, AbatementOptionDto> options = new HashMap<>();
        for (Candidate candidate : candidates) {
            AbatementOptionDto option = candidate.option();
            if (option.code() == null || option.code().isBlank() || options.putIfAbsent(option.code(), option) != null) {
                throw invalidCatalog();
            }
        }

        List<Entry> entries = new ArrayList<>(items.size());
        Set<String> selected = new HashSet<>();
        for (PlanItem item : items) {
            if (item == null || item.annualReductionKg() == null || item.annualReductionKg().signum() <= 0
                    || item.units() == null || item.units().signum() <= 0 || !selected.add(item.code())) {
                throw PlannerClient.invalidResponse();
            }
            AbatementOptionDto option = options.get(item.code());
            if (option == null) throw PlannerClient.invalidResponse();
            validateOption(option);
            if (item.units().multiply(option.annualCo2eReductionKgPerUnit()).compareTo(item.annualReductionKg()) != 0) {
                throw PlannerClient.invalidResponse();
            }
            entries.add(new Entry(item, option));
        }

        entries.sort(Comparator.comparing((Entry entry) -> entry.option().costPerTonneCo2eVnd())
                .thenComparing(entry -> entry.item().code()));
        List<MaccBar> bars = new ArrayList<>(entries.size());
        BigDecimal cursor = BigDecimal.ZERO;
        boolean outOfRange = false;
        for (Entry entry : entries) {
            var option = entry.option();
            var width = entry.item().annualReductionKg().movePointLeft(3);
            var end = cursor.add(width);
            var cost = option.costPerTonneCo2eVnd();
            var payback = option.simplePaybackYears();
            if (cost.abs().compareTo(JS_SAFE_INTEGER) > 0 || exceedsIntegerRange(payback)
                    || !isVisibleInBrowser(cursor, end)) {
                outOfRange = true;
            }
            bars.add(new MaccBar(entry.item().code(), option.lifetimeYears(), width, cursor, end, cost, payback));
            cursor = end;
        }
        if (cursor.movePointRight(3).compareTo(totals.annualReductionKg()) != 0) {
            throw PlannerClient.invalidResponse();
        }
        return outOfRange
                ? new MaccCurve(MaccStatus.OUT_OF_RANGE, List.of(), null)
                : new MaccCurve(MaccStatus.READY, List.copyOf(bars), cursor);
    }

    private static void validateOption(AbatementOptionDto option) {
        var capex = option.capexPerUnitVnd();
        var saving = option.annualSavingPerUnitVnd();
        var reduction = option.annualCo2eReductionKgPerUnit();
        var cost = option.costPerTonneCo2eVnd();
        var payback = option.simplePaybackYears();
        if (option.lifetimeYears() <= 0 || capex == null || capex.signum() < 0 || saving == null
                || reduction == null || reduction.signum() <= 0 || cost == null || cost.stripTrailingZeros().scale() > 0
                || (saving.signum() > 0 ? payback == null || payback.signum() < 0 : payback != null)) {
            throw invalidCatalog();
        }
    }

    private static ApiException invalidCatalog() {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_CATALOG", "Invalid solution catalog entry");
    }

    private static boolean exceedsIntegerRange(BigDecimal value) {
        return value != null && value.abs().setScale(0, RoundingMode.DOWN).compareTo(JS_SAFE_INTEGER) > 0;
    }

    private static boolean isVisibleInBrowser(BigDecimal start, BigDecimal end) {
        double browserStart = start.doubleValue();
        double browserEnd = end.doubleValue();
        return Double.isFinite(browserStart) && Double.isFinite(browserEnd) && browserEnd > browserStart;
    }
}
