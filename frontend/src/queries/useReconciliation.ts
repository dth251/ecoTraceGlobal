import { useQuery } from "@tanstack/react-query";
import { reconciliationApi } from "@/api/reconciliation";
import { useIndustrySession } from "@/queries/useIndustryProfile";
import { keys } from "@/queries/keys";

export function useReconciliation(periodId: string | null) {
  const session = useIndustrySession();
  return useQuery({
    queryKey: keys.reconciliation(session, periodId ?? ""),
    queryFn: () => reconciliationApi.report(periodId!),
    enabled: !!session && !!periodId,
    retry: false,
  });
}
