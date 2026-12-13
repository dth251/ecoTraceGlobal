import { api } from "@/api/client";
import type { ReconciliationReport } from "@/types/domain";

export const reconciliationApi = {
  report: (periodId: string) =>
    api<ReconciliationReport>(`/reconciliation?periodId=${encodeURIComponent(periodId)}`),
};
