import { useLayoutEffect, useRef, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { reconciliationApi } from "@/api/reconciliation";
import { industrySessionKey, useIndustrySession } from "@/queries/useIndustryProfile";
import { keys } from "@/queries/keys";
import type { useReconciliation } from "@/queries/useReconciliation";
import type { ReconciliationView } from "@/types/domain";

export const reconciliationExplanationCodes = new Set([
  "MASS_BALANCE",
  "ENERGY_INTENSITY",
  "SHIPMENT_MATCH",
  "PERIOD_CONTINUITY",
]);

const status = z.enum(["PASSED", "WARNING", "FAILED", "SKIPPED"]);
const count = z.number().int().nonnegative();
const envelope = z.object({
  report: z.object({
    periodId: z.string(),
    checkedAt: z.string().datetime({ offset: true }),
    status,
    passed: count,
    warnings: count,
    failed: count,
    skipped: count,
    checks: z.array(
      z.object({
        code: z.string(),
        status,
        message: z.string(),
        messageEn: z.string(),
        actual: z.number().nullish(),
        expected: z.number().nullish(),
        unit: z.string().nullish(),
        details: z.record(z.unknown()),
        documentIds: z.array(z.string()),
        activityIds: z.array(z.string()),
      }),
    ),
  }),
  explanations: z.array(z.unknown()),
});

type Attempt = { controller: AbortController; number: number };
type RequestState = "idle" | "running" | "error";

export function useReconciliationExplanation(periodId: string, query: ReturnType<typeof useReconciliation>) {
  const session = useIndustrySession();
  const client = useQueryClient();
  const attempt = useRef<Attempt | null>(null);
  const attemptNumber = useRef(0);
  const [state, setState] = useState<RequestState>("idle");

  useLayoutEffect(() => {
    const key = keys.reconciliation(session, periodId);
    setState("idle");
    const cancel = () => {
      attempt.current?.controller.abort();
      attempt.current = null;
      attemptNumber.current++;
    };
    const unsubscribe = client.getQueryCache().subscribe((event) => {
      if (event.type !== "updated" && event.type !== "removed") return;
      if (
        event.query.queryKey.length !== key.length ||
        !key.every((part, index) => event.query.queryKey[index] === part)
      )
        return;
      if (
        event.type === "removed" ||
        event.query.state.fetchStatus !== "idle" ||
        event.query.state.isInvalidated
      ) {
        cancel();
        setState("idle");
      }
    });
    return () => {
      unsubscribe();
      cancel();
    };
  }, [client, periodId, session]);

  const ready =
    !!session &&
    !!periodId &&
    query.isSuccess &&
    !query.isFetching &&
    query.data.periodId === periodId &&
    query.data.checks.some(({ code }) => reconciliationExplanationCodes.has(code));

  async function explain() {
    if (!ready || attempt.current || industrySessionKey() !== session) return;
    const key = keys.reconciliation(session, periodId);
    const initial = client.getQueryState(key);
    if (!initial || initial.status !== "success" || initial.fetchStatus !== "idle" || initial.isInvalidated)
      return;

    const controller = new AbortController();
    const number = ++attemptNumber.current;
    attempt.current = { controller, number };
    setState("running");
    const isCurrent = () => {
      const latest = client.getQueryState(key);
      return (
        !controller.signal.aborted &&
        attemptNumber.current === number &&
        industrySessionKey() === session &&
        latest?.fetchStatus === "idle" &&
        !latest.isInvalidated &&
        latest.dataUpdateCount === initial.dataUpdateCount
      );
    };
    try {
      const response = await reconciliationApi.explain(periodId, controller.signal);
      if (!isCurrent()) return;
      if (!envelope.safeParse(response).success || response.report.periodId !== periodId) {
        setState("error");
        return;
      }
      client.setQueryData<ReconciliationView>(key, {
        ...response.report,
        explanations: response.explanations,
      });
      setState("idle");
    } catch {
      if (isCurrent()) setState("error");
    } finally {
      if (attempt.current?.number === number) attempt.current = null;
    }
  }

  return {
    explain,
    canExplain: ready && state !== "running",
    running: state === "running",
    failed: state === "error",
  };
}
