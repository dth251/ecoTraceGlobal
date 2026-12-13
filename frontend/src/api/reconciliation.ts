import { api } from "@/api/client";
import type { ExplainedReport, ReconciliationView } from "@/types/domain";

export const reconciliationApi = {
  report: (periodId: string) =>
    api<ReconciliationView>(`/reconciliation?periodId=${encodeURIComponent(periodId)}`),
  explain: (periodId: string, signal: AbortSignal) =>
    api<ExplainedReport>(
      `/reconciliation/explain?periodId=${encodeURIComponent(periodId)}`,
      { method: "POST", signal },
      false,
    ),
};
