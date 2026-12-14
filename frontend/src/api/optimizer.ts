import { api, json } from "@/api/client";
import { parseConstraint } from "@/lib/optimizerConstraints";
import type {
  OptimizerConstraint,
  Recommendation,
  ScenarioRequest,
  ScenarioResult,
  UpdateOptimizerConstraintRequest,
} from "@/types/domain";
import type { ExplainedPlan, OptimizerConstraints, PlanRequest, PlanResponse } from "@/types/planner";

/** Hình dạng backend trả về cho POST /scenarios/simulate */
interface ScenarioResponse {
  baselineCo2e: number;
  projectedCo2e: number;
}

export const optimizerApi = {
  getConstraints: (facilityId: string, signal?: AbortSignal) =>
    api<OptimizerConstraints>(`/facilities/${encodeURIComponent(facilityId)}/optimizer-constraints`, { signal }),
  plan: (periodId: string, body: PlanRequest, signal?: AbortSignal) =>
    api<PlanResponse>(`/periods/${periodId}/optimizer/plan`, { method: "POST", ...json(body), signal }),
  explainPlan: (periodId: string, body: PlanRequest, signal?: AbortSignal) =>
    api<ExplainedPlan>(`/periods/${encodeURIComponent(periodId)}/optimizer/plan/explanation`, {
      method: "POST", ...json(body), signal,
    }),
  constraints: (facilityId: string) =>
    api<OptimizerConstraint>(
      `/facilities/${encodeURIComponent(facilityId)}/optimizer-constraints`,
      {},
      true,
      parseConstraint,
    ),
  updateConstraints: (facilityId: string, body: UpdateOptimizerConstraintRequest) =>
    api<OptimizerConstraint>(
      `/facilities/${encodeURIComponent(facilityId)}/optimizer-constraints`,
      { method: "PUT", ...json(body) },
      true,
      parseConstraint,
    ),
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
