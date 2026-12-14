package com.ecotrace.optimizer.plan;

import com.ecotrace.optimizer.plan.PlannerDtos.Basis;
import com.ecotrace.optimizer.plan.PlannerDtos.Mode;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanResponse;
import com.ecotrace.optimizer.plan.PlannerDtos.Status;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public final class PlanExplanationDtos {
    private PlanExplanationDtos() {}

    public enum Source { GEMINI, TEMPLATE, FALLBACK }
    public enum Layout { OUTCOME_FIRST, ACTIONS_FIRST, NOTICE }
    public enum Focus { MAIN_REDUCTION, PAYBACK, ROOF_USE, UNSPENT, NONE }
    enum TargetState { NONE, MET, MISSED }

    public record ExplainedPlan(PlanResponse plan, PlanExplanation explanation) {}

    public record PlanExplanation(Source source, Layout layout, Focus focus, String textVi, String textEn) {}

    record ChoiceRequest(Mode mode, Basis basis, Status status,
                         @JsonProperty("target_state") TargetState targetState, boolean assumption,
                         @JsonProperty("focus_choices") List<Focus> focusChoices) {}

    record ChoiceResponse(Source source, Layout layout, Focus focus) {}
}
