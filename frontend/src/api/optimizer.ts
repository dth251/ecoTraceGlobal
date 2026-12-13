import { api, json } from "@/api/client";
import type { Recommendation, ScenarioRequest, ScenarioResult } from "@/types/domain";
import type { OptimizerConstraints, PlanRequest, PlanResponse } from "@/types/planner";

/** Hình dạng backend trả về cho POST /scenarios/simulate */
interface ScenarioResponse {
  baselineCo2e: number;
  projectedCo2e: number;
}

export const optimizerApi = {
  getConstraints: (facilityId: string, signal?: AbortSignal) =>
    api<OptimizerConstraints>(`/facilities/${facilityId}/optimizer-constraints`, { signal }),
  plan: (periodId: string, body: PlanRequest, signal?: AbortSignal) =>
    api<PlanResponse>(`/periods/${periodId}/optimizer/plan`, { method: "POST", ...json(body), signal }),
  generate: (periodId: string) =>
    api<Recommendation[]>(`/periods/${periodId}/recommendations/generate`, { method: "POST" }),
  list: (periodId: string) => api<Recommendation[]>(`/periods/${periodId}/recommendations`),
  simulate: async (body: ScenarioRequest): Promise<ScenarioResult> => {
    const r = await api<ScenarioResponse>("/scenarios/simulate", {
      method: "POST",
      ...json({ periodId: body.periodId, type: body.scenario, parameters: body.params }),
    });
    const baselineKg = Number(r.baselineCo2e);
    const scenarioKg = Number(r.projectedCo2e);
    return { baselineKg, scenarioKg, reductionKg: baselineKg - scenarioKg };
  },
};
