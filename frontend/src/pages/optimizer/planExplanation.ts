import type { ExplainedPlan, PlanExplanation, PlanResponse } from "@/types/planner";

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isPlan(value: unknown): value is PlanResponse {
  if (!isRecord(value)) return false;
  const { periodId, facilityId, mode, basis, status, items, warnings, totals, assumption } = value;
  if (typeof periodId !== "string" || !periodId.trim() || typeof facilityId !== "string" || !facilityId.trim()
    || (mode !== "MAX_REDUCTION" && mode !== "MIN_COST")
    || (basis !== "INVENTORY" && basis !== "PROJECT_MONTHS" && basis !== "EQUIPMENT_ONLY")
    || typeof assumption !== "boolean" || !Array.isArray(items) || !Array.isArray(warnings)
    || !items.every((item) => isRecord(item) && typeof item.code === "string")
    || !warnings.every((warning) => isRecord(warning) && typeof warning.code === "string")) {
    return false;
  }
  if (status === "INFEASIBLE") {
    return mode === "MIN_COST" && items.length === 0 && !Object.hasOwn(value, "totals") && !Object.hasOwn(value, "macc");
  }
  return (status === "OPTIMAL" || status === "FEASIBLE") && isRecord(totals)
    && [totals.investmentVnd, totals.annualSavingVnd, totals.annualReductionKg, totals.roofUsedM2].every(Number.isFinite);
}

function isText(value: unknown): value is string {
  return typeof value === "string" && value.trim().length > 0 && [...value].length <= 2_400;
}

function isExplanation(value: unknown, empty: boolean): value is PlanExplanation {
  if (!isRecord(value) || Object.keys(value).length !== 5 || !isText(value.textVi) || !isText(value.textEn)) return false;
  const { source, layout, focus } = value;
  if (empty) return layout === "NOTICE" && source === "TEMPLATE" && focus === "NONE";
  return (layout === "OUTCOME_FIRST" || layout === "ACTIONS_FIRST")
    && (source === "TEMPLATE" || source === "FALLBACK" || source === "GEMINI")
    && (focus === "MAIN_REDUCTION" || focus === "PAYBACK" || focus === "ROOF_USE" || focus === "UNSPENT" || focus === "NONE");
}

export function isExplainedPlan(value: unknown): value is ExplainedPlan {
  return isRecord(value) && Object.keys(value).length === 2 && isPlan(value.plan)
    && isExplanation(value.explanation, value.plan.items.length === 0);
}

/** Compare parsed JSON from D3 and D6 without erasing order, types, or missing fields. */
export function samePlanJson(a: unknown, b: unknown): boolean {
  if (typeof a === "number" || typeof b === "number") return Number.isFinite(a) && a === b;
  if (Array.isArray(a) || Array.isArray(b)) {
    return Array.isArray(a) && Array.isArray(b) && a.length === b.length
      && a.every((value, index) => samePlanJson(value, b[index]));
  }
  if (isRecord(a) && isRecord(b)) {
    const keys = Object.keys(a);
    return keys.length === Object.keys(b).length
      && keys.every((key) => Object.hasOwn(b, key) && samePlanJson(a[key], b[key]));
  }
  return a === b && (typeof a === "string" || typeof a === "boolean" || a === null);
}
