package com.ecotrace.optimizer.plan;

import com.ecotrace.optimizer.plan.PlannerDtos.Mode;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanItem;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanRequest;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanResponse;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanTotals;
import com.ecotrace.optimizer.plan.PlannerDtos.Pool;
import com.ecotrace.optimizer.plan.PlannerDtos.SolverResponse;
import com.ecotrace.optimizer.plan.PlannerDtos.Status;
import com.ecotrace.optimizer.plan.PlannerDtos.Warning;
import com.ecotrace.optimizer.plan.PlannerInputs.Candidate;
import com.ecotrace.optimizer.plan.PlannerInputs.Snapshot;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static java.math.BigDecimal.ZERO;

@Service
public class PlannerService {
    private static final BigDecimal JS_SAFE_INTEGER = BigDecimal.valueOf(9_007_199_254_740_991L);

    private final PlannerInputs inputs;
    private final PlannerClient client;

    public PlannerService(PlannerInputs inputs, PlannerClient client) {
        this.inputs = inputs;
        this.client = client;
    }

    public PlanResponse plan(UUID periodId, PlanRequest request) {
        Snapshot snapshot = inputs.load(periodId, request);
        SolverResponse solved = snapshot.candidates().isEmpty()
                ? new SolverResponse(request.mode() == Mode.MIN_COST ? Status.INFEASIBLE : Status.OPTIMAL, List.of())
                : client.solve(snapshot.solverRequest());

        var items = validateSelection(snapshot, solved);
        var totals = solved.status() == Status.INFEASIBLE ? null : totals(request, snapshot, items);
        var macc = solved.status() == Status.INFEASIBLE ? null : PlanMacc.build(snapshot.candidates(), items, totals);
        boolean assumption = items.stream().anyMatch(PlanItem::assumption);
        var warnings = warnings(snapshot, solved.status(), items, assumption);
        var target = snapshot.target();
        var targetKg = target == null ? null : BigDecimal.valueOf(target.microKg(), 6);

        return new PlanResponse(periodId, request.facilityId(), request.mode(), request.basis(), solved.status(),
                request.budgetVnd(), checked(snapshot.roofAreaM2()), checked(snapshot.baselineKg()),
                snapshot.projectedFromMonths(), target == null ? null : target.pct(), targetKg,
                target == null ? null : target.year(),
                target == null ? null : totals != null && totals.annualReductionKg().compareTo(targetKg) >= 0,
                assumption, warnings, items, totals, macc);
    }

    private static List<PlanItem> validateSelection(Snapshot snapshot, SolverResponse solved) {
        if (solved == null || solved.status() == null || solved.selection() == null) {
            throw PlannerClient.invalidResponse();
        }
        var solverRequest = snapshot.solverRequest();
        if (solved.status() == Status.INFEASIBLE) {
            if (solverRequest.mode() != Mode.MIN_COST || !solved.selection().isEmpty()) {
                throw PlannerClient.invalidResponse();
            }
            return List.of();
        }
        if (solved.selection().size() > snapshot.candidates().size()) throw PlannerClient.invalidResponse();

        var candidates = snapshot.candidates().stream().collect(Collectors.toMap(c -> c.option().code(), c -> c));
        var items = new ArrayList<PlanItem>();
        String previousCode = "";
        long cost = 0;
        long reduction = 0;
        var byPool = new EnumMap<Pool, Long>(Pool.class);
        BigDecimal roof = ZERO;

        for (var selection : solved.selection()) {
            if (selection == null || selection.code() == null || selection.lots() == null
                    || selection.code().compareTo(previousCode) <= 0) {
                throw PlannerClient.invalidResponse();
            }
            Candidate candidate = candidates.get(selection.code());
            if (candidate == null || selection.lots() <= 0 || selection.lots() > candidate.solverOption().limit()) {
                throw PlannerClient.invalidResponse();
            }
            previousCode = selection.code();
            var option = candidate.solverOption();
            int lots = selection.lots();
            cost += option.costMilliVnd() * lots;
            long reduced = option.reductionMicroKg() * lots;
            reduction += reduced;
            byPool.merge(option.pool(), reduced, Long::sum);

            PlanItem item = toItem(candidate, lots);
            roof = roof.add(item.roofUsedM2());
            items.add(item);
        }
        var budget = solverRequest.budgetMilliVnd();
        var target = solverRequest.targetMicroKg();
        var caps = solverRequest.capsMicroKg();
        if (budget != null && cost > budget
                || target != null && reduction < target
                || caps != null && byPool.entrySet().stream().anyMatch(entry -> entry.getValue() > caps.get(entry.getKey()))
                || snapshot.roofAreaM2() != null && roof.compareTo(snapshot.roofAreaM2()) > 0) {
            throw PlannerClient.invalidResponse();
        }
        return List.copyOf(items);
    }

    private static PlanItem toItem(Candidate candidate, int lots) {
        var option = candidate.option();
        BigDecimal units = candidate.unitsPerLot().multiply(BigDecimal.valueOf(lots));
        BigDecimal roof = option.constraintPerUnit() == null ? ZERO : units.multiply(option.constraintPerUnit());
        return new PlanItem(option.code(), option.nameVi(), option.nameEn(), lots, checked(units), option.unit(),
                checked(units.multiply(option.capexPerUnitVnd())),
                checked(units.multiply(option.annualSavingPerUnitVnd())),
                checked(units.multiply(option.annualCo2eReductionKgPerUnit())),
                checked(roof), option.assumption(), option.assumptions(), option.source());
    }

    private static PlanTotals totals(PlanRequest request, Snapshot snapshot, List<PlanItem> items) {
        BigDecimal investment = sum(items, PlanItem::investmentVnd);
        BigDecimal saving = sum(items, PlanItem::annualSavingVnd);
        BigDecimal reduction = sum(items, PlanItem::annualReductionKg);
        BigDecimal roof = sum(items, PlanItem::roofUsedM2);
        BigDecimal unspent = request.budgetVnd() == null ? null : request.budgetVnd().subtract(investment);
        BigDecimal payback = saving.signum() <= 0 ? null : investment.divide(saving, 2, RoundingMode.HALF_UP);
        BigDecimal baseline = snapshot.baselineKg();
        BigDecimal remaining = baseline == null ? null : baseline.subtract(reduction);
        BigDecimal pct = baseline == null ? null : reduction.movePointRight(2).divide(baseline, 4, RoundingMode.HALF_UP);
        return new PlanTotals(investment, checked(unspent), saving, reduction, roof, checked(payback),
                checked(remaining), pct);
    }

    private static List<Warning> warnings(Snapshot snapshot, Status status, List<PlanItem> items, boolean assumption) {
        var warnings = new ArrayList<>(snapshot.warnings());
        if (assumption) warnings.add(new Warning("ASSUMED_DATA", null));
        if (status == Status.FEASIBLE) warnings.add(new Warning("OPTIMUM_UNPROVEN", null));
        if (status != Status.INFEASIBLE && items.isEmpty()) warnings.add(new Warning("NO_SELECTION", null));
        return warnings.stream().distinct().sorted(Comparator.comparing(Warning::code)
                .thenComparing(Warning::optionCode, Comparator.nullsFirst(Comparator.naturalOrder()))).toList();
    }

    private static BigDecimal sum(List<PlanItem> items, Function<PlanItem, BigDecimal> field) {
        return checked(items.stream().map(field).reduce(ZERO, BigDecimal::add));
    }

    private static BigDecimal checked(BigDecimal value) {
        if (value != null && value.abs().setScale(0, RoundingMode.DOWN).compareTo(JS_SAFE_INTEGER) > 0) {
            throw PlannerInputs.rangeError();
        }
        return value;
    }
}
