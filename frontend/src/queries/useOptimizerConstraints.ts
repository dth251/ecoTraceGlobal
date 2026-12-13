import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError } from "@/api/client";
import { optimizerApi } from "@/api/optimizer";
import { industrySessionKey, useIndustrySession } from "@/queries/useIndustryProfile";
import { keys } from "@/queries/keys";
import { useAuthStore } from "@/stores/authStore";
import type { UpdateOptimizerConstraintRequest } from "@/types/domain";

export function useOptimizerConstraints(facilityId: string | null) {
  const session = useIndustrySession();
  const client = useQueryClient();
  const key = keys.optimizerConstraints(session, facilityId ?? "");
  const query = useQuery({
    queryKey: key,
    queryFn: () => optimizerApi.constraints(facilityId!),
    enabled: !!session && !!facilityId,
    retry: false,
  });
  const save = useMutation({
    mutationFn: ({
      id,
      origin,
      body,
    }: {
      id: string;
      origin: string;
      body: UpdateOptimizerConstraintRequest;
    }) => {
      if (origin !== industrySessionKey()) throw new ApiError(401, "SESSION_CHANGED", "Session changed");
      return optimizerApi.updateConstraints(id, body);
    },
    onSuccess: async (value, { id, origin }) => {
      if (origin !== industrySessionKey()) return;
      const savedKey = keys.optimizerConstraints(origin, id);
      await client.cancelQueries({ queryKey: savedKey });
      if (origin !== industrySessionKey()) return;
      client.setQueryData(savedKey, value);
      // D3 reads numbers, while the form keeps decimal strings for precision.
      const { sessionVersion, user } = useAuthStore.getState();
      if (user) {
        void client.invalidateQueries({ queryKey: keys.budgetConstraints(sessionVersion, user.id, id) });
      }
    },
  });
  return { session, query, save };
}
