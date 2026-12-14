import { useLayoutEffect, useRef, useState } from "react";
import { ApiError } from "@/api/client";
import { optimizerApi } from "@/api/optimizer";
import { useAuthStore } from "@/stores/authStore";
import type { PlanExplanation, PlanRequest, PlanResponse } from "@/types/planner";
import { isExplainedPlan, samePlanJson } from "./planExplanation";

type ExplanationState =
  | { kind: "idle" | "pending" | "changed" }
  | { kind: "ready"; explanation: PlanExplanation }
  | { kind: "error"; error: ApiError };

const IDLE: ExplanationState = { kind: "idle" };

interface RequestState {
  plan: PlanResponse;
  key: string;
  expanded: boolean;
  state: ExplanationState;
}

interface InFlight {
  controller: AbortController;
  timeout: ReturnType<typeof setTimeout>;
}

export function usePlanExplanation(periodId: string, request: PlanRequest, plan: PlanResponse) {
  const sessionVersion = useAuthStore((state) => state.sessionVersion);
  const user = useAuthStore((state) => state.user);
  const userId = user?.id;
  const allowed = user?.role === "OWNER" || user?.role === "EDITOR";
  const body = JSON.stringify(request);
  const key = JSON.stringify([sessionVersion, userId, periodId, request.facilityId, body]);
  const [result, setResult] = useState<RequestState>();
  const serial = useRef(0);
  const inFlight = useRef<InFlight>();
  const visible = allowed && result?.plan === plan && result.key === key ? result : undefined;
  const state = visible?.state ?? IDLE;
  if (result && !visible) setResult(undefined);

  function cancel() {
    ++serial.current;
    if (inFlight.current) {
      clearTimeout(inFlight.current.timeout);
      inFlight.current.controller.abort();
      inFlight.current = undefined;
    }
  }

  // Invalidate on commit so a late promise cannot restore a result for the previous plan.
  useLayoutEffect(() => {
    return () => cancel();
  }, [allowed, key, plan]);

  function load() {
    const auth = useAuthStore.getState();
    if (!allowed || inFlight.current || auth.sessionVersion !== sessionVersion || auth.user?.id !== userId
      || (auth.user?.role !== "OWNER" && auth.user?.role !== "EDITOR")) return;

    const version = ++serial.current;
    const controller = new AbortController();
    const current = () => {
      const latest = useAuthStore.getState();
      return serial.current === version && latest.sessionVersion === sessionVersion && latest.user?.id === userId
        && (latest.user?.role === "OWNER" || latest.user?.role === "EDITOR") && !controller.signal.aborted;
    };
    const update = (next: ExplanationState) => setResult({ plan, key, expanded: true, state: next });

    const timeout = setTimeout(() => {
      if (!current()) return;
      cancel();
      update({ kind: "error", error: new ApiError(504, "EXPLANATION_TIMEOUT", "") });
    }, 15_000);
    inFlight.current = { controller, timeout };
    update({ kind: "pending" });

    async function fetchExplanation() {
      try {
        const response = await optimizerApi.explainPlan(periodId, JSON.parse(body) as PlanRequest, controller.signal);
        if (!current()) return;
        if (!isExplainedPlan(response)) throw new ApiError(502, "INVALID_PLAN_EXPLANATION", "");
        update(samePlanJson(plan, response.plan)
          ? { kind: "ready", explanation: response.explanation }
          : { kind: "changed" });
      } catch (error) {
        if (!current()) return;
        update({
          kind: "error",
          error: error instanceof ApiError ? error : new ApiError(0, "NETWORK_ERROR", ""),
        });
      } finally {
        clearTimeout(timeout);
        if (inFlight.current?.controller === controller) inFlight.current = undefined;
      }
    }
    void fetchExplanation();
  }

  return {
    state,
    expanded: visible?.expanded ?? false,
    open: () => {
      if (state.kind === "ready" && visible) setResult({ ...visible, expanded: true });
      else load();
    },
    close: () => {
      cancel();
      setResult(state.kind === "ready" && visible ? { ...visible, expanded: false } : undefined);
    },
    retry: load,
  };
}
