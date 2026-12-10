import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { organizationApi } from "@/api/organization";
import { ApiError } from "@/api/client";
import { keys } from "@/queries/keys";
import { useAuthStore } from "@/stores/authStore";
import type { UpdateIndustryProfileRequest } from "@/types/domain";

export function industrySessionKey() {
  const s = useAuthStore.getState();
  return s.accessToken && s.user ? `${s.user.organizationId}:${s.user.id}:${s.sessionVersion}` : "";
}

export function useIndustrySession() {
  return useAuthStore(s => s.accessToken && s.user ? `${s.user.organizationId}:${s.user.id}:${s.sessionVersion}` : "");
}

export function useIndustryProfile() {
  const session = useIndustrySession();
  const role = useAuthStore(s => s.user?.role);
  const client = useQueryClient();
  const profileQuery = useQuery({queryKey: keys.industryProfile(session), queryFn: organizationApi.industryProfile,
    enabled: !!session, retry: false});
  const normsQuery = useQuery({queryKey: keys.effectiveNorms(session), queryFn: organizationApi.effectiveNorms,
    enabled: !!session, retry: false});
  const saveMutation = useMutation({
    mutationFn: ({body, session: origin}: {body: UpdateIndustryProfileRequest; session: string}) => {
      if (origin !== industrySessionKey()) throw new ApiError(401, "SESSION_CHANGED", "Session changed");
      return organizationApi.updateIndustryProfile(body);
    },
    onSuccess: async (profile, {session: origin}) => {
      if (origin !== industrySessionKey()) return;
      await Promise.all([
        client.cancelQueries({queryKey: keys.industryProfile(origin)}),
        client.cancelQueries({queryKey: keys.effectiveNorms(origin)}),
      ]);
      if (origin !== industrySessionKey()) return;
      client.setQueryData(keys.industryProfile(origin), profile);
      void client.invalidateQueries({queryKey: keys.effectiveNorms(origin)});
      void client.invalidateQueries({queryKey: ["reconciliation"]});
    },
  });
  return {session, profileQuery, normsQuery, saveMutation, canWrite: role === "OWNER" || role === "EDITOR"};
}
