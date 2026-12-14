import { useEffect, useRef, useState } from "react";
import { ApiError } from "@/api/client";
import { optimizerApi } from "@/api/optimizer";
import { useAuthStore } from "@/stores/authStore";
import type { PlanRequest, PlanResponse } from "@/types/planner";

type PlanState =
  | { kind: "idle" }
  | { kind: "pending"; key: string }
  | { kind: "ready"; key: string; data: PlanResponse }
  | { kind: "error"; key: string; error: ApiError };

const IDLE = { kind: "idle" } as const;

export function useBudgetPlan(periodId: string, request: PlanRequest | null) {
  const sessionVersion = useAuthStore((s) => s.sessionVersion);
  const userId = useAuthStore((s) => s.user?.id);
  const body = request && userId ? JSON.stringify(request) : null;
  const key = body && JSON.stringify([sessionVersion, userId, periodId, body]);
  const serial = useRef(0);
  const [state, setState] = useState<PlanState>(IDLE);
  const [retry, setRetry] = useState(0);
  const lastRetry = useRef(0);

  useEffect(() => {
    const version = ++serial.current;
    const immediate = lastRetry.current !== retry;
    lastRetry.current = retry;
    if (!key || !body) {
      setState(IDLE);
      return;
    }
    const payload: PlanRequest = JSON.parse(body);
    const controller = new AbortController();
    const current = () => {
      const auth = useAuthStore.getState();
      return serial.current === version && auth.sessionVersion === sessionVersion && auth.user?.id === userId;
    };
    setState({ kind: "pending", key });
    let timeout: ReturnType<typeof setTimeout> | undefined;

    const debounce = setTimeout(async () => {
      if (!current()) return;
      timeout = setTimeout(() => {
        if (!current()) return;
        controller.abort();
        setState({ kind: "error", key, error: new ApiError(504, "PLANNER_TIMEOUT", "") });
      }, 6000);

      try {
        const data = await optimizerApi.plan(periodId, payload, controller.signal);
        if (!current() || controller.signal.aborted) return;
        if (!data || data.periodId !== periodId || data.facilityId !== payload.facilityId
          || data.mode !== payload.mode || data.basis !== payload.basis
          || (data.budgetVnd ?? undefined) !== payload.budgetVnd
          || (payload.mode === "MIN_COST" && data.targetReductionPct !== payload.targetReductionPct)
          || !["OPTIMAL", "FEASIBLE", "INFEASIBLE"].includes(data.status)
          || !Array.isArray(data.warnings) || !Array.isArray(data.items)
          || (data.status !== "INFEASIBLE" && !data.totals)) {
          throw new ApiError(502, "INVALID_PLANNER_RESPONSE", "");
        }
        setState({ kind: "ready", key, data });
      } catch (error) {
        if (!current() || controller.signal.aborted) return;
        setState({ kind: "error", key, error: error instanceof ApiError
          ? error : new ApiError(0, "NETWORK_ERROR", "") });
      } finally {
        clearTimeout(timeout);
      }
    }, immediate ? 0 : 300);

    return () => {
      clearTimeout(debounce);
      clearTimeout(timeout);
      controller.abort();
    };
  }, [body, key, periodId, retry, sessionVersion, userId]);

  const visible: PlanState = !key ? IDLE : state.kind !== "idle" && state.key === key
    ? state : { kind: "pending", key };
  return { state: visible, retry: () => setRetry((n) => n + 1) };
}
