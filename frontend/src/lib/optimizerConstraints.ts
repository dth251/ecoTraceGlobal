import type { OptimizerConstraint, UpdateOptimizerConstraintRequest } from "@/types/domain";

export interface ConstraintDraft {
  roofAreaM2: string;
  budgetVnd: string;
  targetReductionPct: string;
  targetYear: string;
  note: string;
}
export function buildConstraintRequest(draft: ConstraintDraft): UpdateOptimizerConstraintRequest {
  const decimal = (value: string) => {
    const v = value.trim();
    if (!v) return null;
    if (!/^\d+(\.\d+)?$/.test(v)) throw new Error("constraints.invalidNumber");
    const [whole, fraction = ""] = v.split(".");
    if (whole.replace(/^0+/, "").length > 16 || fraction.length > 2)
      throw new Error("constraints.invalidPrecision");
    return v;
  };
  const roofAreaM2 = decimal(draft.roofAreaM2),
    budgetVnd = decimal(draft.budgetVnd),
    targetReductionPct = decimal(draft.targetReductionPct);
  const year = draft.targetYear.trim();
  if (!!targetReductionPct !== !!year) throw new Error("constraints.targetPair");
  if (targetReductionPct) {
    const [whole, fraction = ""] = targetReductionPct.replace(/^0+(?=\d)/, "").split(".");
    if (
      /^0+(\.0+)?$/.test(targetReductionPct) ||
      whole.length > 3 ||
      (whole > "100" && whole.length === 3) ||
      (whole === "100" && /[1-9]/.test(fraction))
    )
      throw new Error("constraints.invalidTarget");
  }
  if (year && (!/^\d{4}$/.test(year) || Number(year) < 2025 || Number(year) > 2100))
    throw new Error("constraints.invalidYear");
  if (draft.note.length > 1000) throw new Error("constraints.invalidNote");
  return {
    roofAreaM2,
    budgetVnd,
    targetReductionPct,
    targetYear: year ? Number(year) : null,
    note: draft.note.trim() || null,
  };
}
export function parseConstraint(text: string): OptimizerConstraint {
  // Preserve decimal tokens before JSON.parse loses precision; leave quoted strings intact.
  const parsed = JSON.parse(
    text.replace(/"(?:\\.|[^"\\])*"|-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?/g, (token) =>
      token.startsWith('"') ? token : JSON.stringify(token),
    ),
  ) as OptimizerConstraint;
  return { ...parsed, targetYear: parsed.targetYear == null ? null : Number(parsed.targetYear) };
}
