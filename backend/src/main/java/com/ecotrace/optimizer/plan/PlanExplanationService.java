package com.ecotrace.optimizer.plan;

import com.ecotrace.optimizer.plan.PlanExplanationDtos.ChoiceRequest;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ChoiceResponse;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ExplainedPlan;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Focus;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Layout;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Source;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.TargetState;
import com.ecotrace.optimizer.plan.PlannerDtos.Basis;
import com.ecotrace.optimizer.plan.PlannerDtos.Mode;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanRequest;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanResponse;
import com.ecotrace.optimizer.plan.PlannerDtos.Status;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

@Service
public class PlanExplanationService {
    private static final List<Focus> DEFAULT_ORDER =
            List.of(Focus.PAYBACK, Focus.MAIN_REDUCTION, Focus.ROOF_USE, Focus.UNSPENT, Focus.NONE);

    private final PlannerService planner;
    private final PlanExplanationClient client;

    PlanExplanationService(PlannerService planner, PlanExplanationClient client) {
        this.planner = planner;
        this.client = client;
    }

    public ExplainedPlan explain(UUID periodId, PlanRequest request) {
        PlanResponse plan = planner.plan(periodId, request);
        validatePlan(plan, periodId, request);
        if (plan.items().isEmpty()) {
            return respond(plan, new ChoiceResponse(Source.TEMPLATE, Layout.NOTICE, Focus.NONE));
        }

        boolean knownMeasures = plan.items().stream().allMatch(item -> PlanExplanationRenderer.knows(item.code()));
        List<Focus> choices = choicesFor(plan, knownMeasures);
        Focus defaultFocus = DEFAULT_ORDER.stream().filter(choices::contains).findFirst().orElseThrow();
        var fallback = new ChoiceResponse(Source.FALLBACK, Layout.OUTCOME_FIRST, defaultFocus);
        if (!knownMeasures) return respond(plan, fallback);

        TargetState targetState = plan.targetMet() == null ? TargetState.NONE
                : plan.targetMet() ? TargetState.MET : TargetState.MISSED;
        var payload = new ChoiceRequest(plan.mode(), plan.basis(), plan.status(),
                targetState, plan.assumption(), choices);
        var choice = client.choose(payload)
                .filter(candidate -> valid(candidate, choices, defaultFocus))
                .orElse(fallback);
        return respond(plan, choice);
    }

    private static ExplainedPlan respond(PlanResponse plan, ChoiceResponse choice) {
        return new ExplainedPlan(plan, PlanExplanationRenderer.render(plan, choice));
    }

    private static List<Focus> choicesFor(PlanResponse plan, boolean knownMeasures) {
        var choices = new ArrayList<Focus>(4);
        var totals = plan.totals();
        if (knownMeasures && plan.items().size() > 1) choices.add(Focus.MAIN_REDUCTION);
        if (nonnegative(totals.simplePaybackYears()) && positive(totals.annualSavingVnd())) choices.add(Focus.PAYBACK);
        if (positive(totals.roofUsedM2()) && plan.roofAreaM2() != null
                && plan.roofAreaM2().compareTo(totals.roofUsedM2()) >= 0) choices.add(Focus.ROOF_USE);
        if (plan.budgetVnd() != null && positive(totals.unspentVnd())) choices.add(Focus.UNSPENT);
        return choices.isEmpty() ? List.of(Focus.NONE) : List.copyOf(choices);
    }

    private static boolean valid(ChoiceResponse choice, List<Focus> choices, Focus defaultFocus) {
        return choice.source() != null && choice.layout() != null && choice.layout() != Layout.NOTICE
                && choice.focus() != null && choices.contains(choice.focus())
                && (choice.source() == Source.GEMINI
                    || choice.layout() == Layout.OUTCOME_FIRST && choice.focus() == defaultFocus);
    }

    private static void validatePlan(PlanResponse plan, UUID periodId, PlanRequest request) {
        if (plan == null || !periodId.equals(plan.periodId())
                || !request.facilityId().equals(plan.facilityId()) || plan.status() == null
                || plan.mode() != request.mode() || plan.basis() != request.basis()
                || !sameAmount(plan.budgetVnd(), request.budgetVnd()) || plan.items() == null || plan.warnings() == null
                || plan.mode() == Mode.MAX_REDUCTION && !nonnegative(plan.budgetVnd())
                || plan.basis() == Basis.PROJECT_MONTHS
                    && (plan.projectedFromMonths() == null || plan.projectedFromMonths() < 1
                        || plan.projectedFromMonths() > 11)) {
            throw PlannerClient.invalidResponse();
        }
        if ((plan.targetReductionPct() == null) != (plan.targetMet() == null)
                || plan.targetReductionPct() != null && !positive(plan.targetReductionPct())
                || plan.basis() == Basis.EQUIPMENT_ONLY
                    && (plan.mode() == Mode.MIN_COST || plan.targetMet() != null)) {
            throw PlannerClient.invalidResponse();
        }
        if (plan.status() == Status.INFEASIBLE) {
            if (plan.mode() != Mode.MIN_COST || !Boolean.FALSE.equals(plan.targetMet()) || !plan.items().isEmpty()
                    || plan.totals() != null || plan.macc() != null) {
                throw PlannerClient.invalidResponse();
            }
            return;
        }
        var totals = plan.totals();
        if (totals == null || !nonnegative(totals.investmentVnd()) || !nonnegative(totals.annualReductionKg())
                || !nonnegative(totals.roofUsedM2()) || totals.annualSavingVnd() == null
                || plan.mode() == Mode.MIN_COST && !Boolean.TRUE.equals(plan.targetMet())) {
            throw PlannerClient.invalidResponse();
        }
        var seen = new HashSet<String>();
        for (var item : plan.items()) {
            if (item == null || item.code() == null || item.code().isBlank() || !seen.add(item.code())
                    || item.lots() <= 0 || !positive(item.units()) || !positive(item.annualReductionKg())) {
                throw PlannerClient.invalidResponse();
            }
        }
    }

    private static boolean sameAmount(BigDecimal left, BigDecimal right) {
        return left == null ? right == null : right != null && left.compareTo(right) == 0;
    }

    private static boolean nonnegative(BigDecimal value) {
        return value != null && value.signum() >= 0;
    }

    private static boolean positive(BigDecimal value) {
        return value != null && value.signum() > 0;
    }
}
