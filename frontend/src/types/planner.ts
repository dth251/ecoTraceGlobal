export type PlanBasis = "INVENTORY" | "PROJECT_MONTHS" | "EQUIPMENT_ONLY";
export type PlanMode = "MAX_REDUCTION" | "MIN_COST";

export interface OptimizerConstraints {
  facilityId: string;
  budgetVnd?: number | null;
  roofAreaM2?: number | null;
  targetReductionPct?: number | null;
  targetYear?: number | null;
}

export interface PlanRequest {
  facilityId: string;
  mode: PlanMode;
  basis: PlanBasis;
  budgetVnd?: number;
  targetReductionPct?: number;
  roofAreaM2?: number;
  ledCount: number;
  motorCount: number;
  motorKwEach: number;
  oilBoilerTph: number;
}

export interface PlanItem {
  code: string;
  nameVi: string;
  nameEn: string;
  lots: number;
  units: number;
  unit: string;
  investmentVnd: number;
  annualSavingVnd: number;
  annualReductionKg: number;
  roofUsedM2: number;
  assumption: boolean;
  assumptions: string;
  source: string;
}

export interface PlanTotals {
  investmentVnd: number;
  unspentVnd?: number | null;
  annualSavingVnd: number;
  annualReductionKg: number;
  roofUsedM2: number;
  simplePaybackYears?: number | null;
  remainingKg?: number | null;
  reductionPct?: number | null;
}

export interface MaccBar {
  code: string;
  lifetimeYears: number;
  annualReductionTonnes: number;
  startTonnes: number;
  endTonnes: number;
  costPerTonneCo2eVnd: number;
  simplePaybackYears?: number | null;
}

export type MaccCurve =
  | { status: "READY"; bars: MaccBar[]; totalReductionTonnes: number }
  | { status: "OUT_OF_RANGE"; bars: []; totalReductionTonnes?: never };

export interface PlanResponse {
  periodId: string;
  facilityId: string;
  mode: PlanMode;
  basis: PlanBasis;
  status: "OPTIMAL" | "FEASIBLE" | "INFEASIBLE";
  budgetVnd?: number | null;
  roofAreaM2?: number | null;
  baselineKg?: number | null;
  projectedFromMonths?: number | null;
  assumption: boolean;
  warnings: { code: string; optionCode?: string }[];
  items: PlanItem[];
  totals?: PlanTotals | null;
  targetReductionPct?: number | null;
  targetKg?: number | null;
  targetMet?: boolean | null;
  targetYear?: number | null;
  macc?: MaccCurve | null;
}

export type PlanExplanationSource = "GEMINI" | "TEMPLATE" | "FALLBACK";
export type PlanExplanationLayout = "OUTCOME_FIRST" | "ACTIONS_FIRST" | "NOTICE";
export type PlanExplanationFocus = "MAIN_REDUCTION" | "PAYBACK" | "ROOF_USE" | "UNSPENT" | "NONE";

export interface PlanExplanation {
  source: PlanExplanationSource;
  layout: PlanExplanationLayout;
  focus: PlanExplanationFocus;
  textVi: string;
  textEn: string;
}

export interface ExplainedPlan {
  plan: PlanResponse;
  explanation: PlanExplanation;
}
