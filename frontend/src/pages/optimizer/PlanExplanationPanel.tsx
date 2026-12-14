import { useId, useRef } from "react";
import { useTranslation } from "react-i18next";
import type { ApiError } from "@/api/client";
import { Button } from "@/components/ui/Button";
import { useAuthStore } from "@/stores/authStore";
import type { PlanRequest, PlanResponse } from "@/types/planner";
import { usePlanExplanation } from "./usePlanExplanation";

export interface PlanExplanationPanelProps {
  periodId: string;
  request: PlanRequest;
  plan: PlanResponse;
  onRefreshPlan: () => void;
}

const prefix = "optimizer.planExplanation";
const errorPrefix = "optimizer.budgetSimulator.error";
const inputErrors = new Set([
  "VALIDATION_ERROR", "BASELINE_UNAVAILABLE", "INVALID_PERIOD_BASIS", "TARGET_REQUIRED",
  "TARGET_REQUIRES_BASELINE", "EMPTY_CATALOG", "NO_SUPPORTED_OPTIONS", "INVALID_CATALOG", "PLANNER_RANGE",
]);

function errorKey(error: ApiError, mode: PlanRequest["mode"]) {
  if (error.status === 401) return `${errorPrefix}.${error.code === "SESSION_CHANGED" ? "SESSION_CHANGED" : "UNAUTHORIZED"}`;
  if (error.status === 403) return `${errorPrefix}.FORBIDDEN`;
  if (error.status === 404) return `${errorPrefix}.NOT_FOUND`;
  if ((error.status === 400 || error.status === 422) && inputErrors.has(error.code)) {
    if (error.code === "BASELINE_UNAVAILABLE" && mode === "MIN_COST") return `${prefix}.baselineRequired`;
    return `${errorPrefix}.${error.code}`;
  }
  return `${prefix}.unavailable`;
}

export function PlanExplanationPanel(props: PlanExplanationPanelProps) {
  const session = useAuthStore((state) => state.sessionVersion);
  const user = useAuthStore((state) => state.user);
  if (user?.role !== "OWNER" && user?.role !== "EDITOR") return null;

  return <ExplanationPanel key={JSON.stringify([session, user.id, props.periodId, props.request])} {...props} />;
}

function ExplanationPanel({ periodId, request, plan, onRefreshPlan }: PlanExplanationPanelProps) {
  const { t, i18n } = useTranslation();
  const msg = (name: string) => t(`${prefix}.${name}`);
  const id = useId();
  const trigger = useRef<HTMLButtonElement>(null);
  const { state, expanded, open, close, retry } = usePlanExplanation(periodId, request, plan);
  const result = state.kind === "ready" ? state.explanation : null;
  const error = state.kind === "error" ? state.error : null;
  const canRefresh = state.kind === "changed" || error?.status === 400 || error?.status === 422;
  const canRetry = error && (error.status === 0 || error.status >= 500);
  const lang = (i18n.resolvedLanguage ?? i18n.language).startsWith("en") ? "en" : "vi";

  return (
    <section className="min-w-0 rounded-xl border border-slate-200 bg-white p-3" data-testid="plan-explanation">
      <Button
        ref={trigger}
        variant="secondary"
        size="sm"
        type="button"
        aria-controls={id}
        aria-expanded={expanded}
        onClick={(event) => {
          if (event.detail > 1) return;
          if (expanded) {
            close();
            trigger.current?.focus();
          } else open();
        }}
      >
        {msg(expanded ? "collapse" : state.kind === "ready" ? "reopen" : "open")}
      </Button>
      <div id={id} hidden={!expanded}>
        {expanded && <div className="mt-3 space-y-2 text-sm">
          {state.kind === "pending" && <p role="status">{msg("pending")}</p>}
          {result && <>
            <h4 className="font-semibold">{msg("title")}</h4>
            <p className="text-xs text-slate-600" data-source={result.source}>{msg(`source.${result.source}`)}</p>
            <p className="whitespace-pre-line break-words">{lang === "en" ? result.textEn : result.textVi}</p>
          </>}
          {state.kind === "changed" && <p role="status">{msg("changed")}</p>}
          {error && <p role="alert" className="text-red-700">{t(errorKey(error, request.mode))}</p>}
          {canRetry && <Button size="sm" variant="secondary" type="button" onClick={retry}>{msg("retry")}</Button>}
          {canRefresh && <Button size="sm" variant="secondary" type="button" onClick={() => {
            close();
            onRefreshPlan();
          }}>{msg("refresh")}</Button>}
        </div>}
      </div>
    </section>
  );
}
