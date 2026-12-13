import { useIndustrySession } from "@/queries/useIndustryProfile";
import { useQuery } from "@tanstack/react-query";
import { passportsApi } from "@/api/passports";
import { keys } from "@/queries/keys";

// TODO Sprint 5
export function usePassports(periodId: string | null) {
  const session = useIndustrySession();
  return useQuery({
    queryKey: [...keys.passports(periodId ?? ""), session],
    queryFn: () => passportsApi.list(periodId!),
    enabled: !!periodId && !!session,
  });
}

export function usePublicVerification(code: string | undefined) {
  return useQuery({
    queryKey: keys.verify(code ?? ""),
    queryFn: () => passportsApi.verify(code!),
    enabled: !!code,
    retry: false,
  });
}
