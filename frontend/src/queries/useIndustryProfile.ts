import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { organizationApi } from "@/api/organization";
import { keys } from "@/queries/keys";
import { useAuthStore } from "@/stores/authStore";
import type { UpdateIndustryProfileRequest } from "@/types/domain";

export function industrySessionKey() {
  const s = useAuthStore.getState();
  return s.accessToken && s.user ? `${s.user.organizationId}:${s.user.id}:${s.sessionVersion}` : "";
}

export function useIndustryProfile() {
  const session = useAuthStore(s => s.accessToken && s.user ? `${s.user.organizationId}:${s.user.id}:${s.sessionVersion}` : "");
  const role = useAuthStore(s => s.user?.role);
  const client = useQueryClient();
  const profileQuery = useQuery({queryKey: keys.industryProfile(session), queryFn: organizationApi.industryProfile,
    enabled: !!session, retry: false});
  const normsQuery = useQuery({queryKey: keys.effectiveNorms(session), queryFn: organizationApi.effectiveNorms,
    enabled: !!session, retry: false});
  const saveMutation = useMutation({
    mutationFn: (body: UpdateIndustryProfileRequest) => organizationApi.updateIndustryProfile(body),
    onMutate: () => ({session}),
    onSuccess: (profile, _body, context) => {
      if (context.session !== industrySessionKey()) return;
      client.setQueryData(keys.industryProfile(context.session), profile);
      void client.invalidateQueries({queryKey: keys.effectiveNorms(context.session)});
      void client.invalidateQueries({queryKey: ["reconciliation"]});
    },
  });
  return {session, profileQuery, normsQuery, saveMutation, canWrite: role === "OWNER" || role === "EDITOR"};
}
