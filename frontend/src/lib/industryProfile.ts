import type { Industry, IndustryProfile, NormMetric, UpdateIndustryProfileRequest } from "@/types/domain";

export interface IndustryProfileDraft { industry: Industry; electricity: string; materialLoss: string }
export class IndustryProfileInputError extends Error {
  constructor(public field: "electricity" | "materialLoss") { super(field); }
}

function decimal(text: string, field: "electricity" | "materialLoss"): number {
  const value = text.trim();
  const [integer, fraction = ""] = value.split(".");
  const canonical = integer.replace(/^0+(?=\d)/, "") + (fraction.replace(/0+$/, "") ? "." + fraction.replace(/0+$/, "") : "");
  const number = Number(value);
  if (!/^\d{1,12}(\.\d{1,6})?$/.test(value) || !Number.isFinite(number) || String(number) !== canonical ||
      (field === "materialLoss" && number >= 100)) throw new IndustryProfileInputError(field);
  return number;
}

export function buildIndustryProfileRequest(draft: IndustryProfileDraft, saved: IndustryProfile): UpdateIndustryProfileRequest {
  const norms: UpdateIndustryProfileRequest["norms"] = [];
  for (const [field, metric] of [["electricity", "ELECTRICITY_KWH_PER_T"], ["materialLoss", "MATERIAL_LOSS_PCT"]] as const) {
    if (!draft[field].trim()) continue;
    norms.push({metric: metric as NormMetric, value: decimal(draft[field], field),
      note: saved.norms.find(n => n.metric === metric)?.note ?? null});
  }
  return { industry: draft.industry, norms };
}
