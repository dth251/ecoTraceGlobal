import type { CheckResult, ExplanationGroup } from "@/types/domain";

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
export const labels = {
  SHIPMENT: "shipment",
  MATCHED: "matched",
  CANDIDATE: "candidate",
  RELATED: "related",
} as const;
export const sources = { GEMINI: "gemini", TEMPLATE: "template", BACKEND: "backend" } as const;

export function explanationFor(groups: ExplanationGroup[], check: CheckResult) {
  const matches = groups.filter((group) => group?.code === check.code);
  if (matches.length !== 1 || matches[0].status !== check.status) return undefined;
  const group = matches[0];
  if (
    !Array.isArray(group.items) ||
    !group.items.length ||
    group.items.length > 5 ||
    !Number.isSafeInteger(group.totalCases) ||
    group.totalCases < group.items.length
  )
    return undefined;
  const allowedIds = new Set(check.documentIds);
  const itemKeys = new Set<string>();
  const items = [];
  for (const item of group.items) {
    if (
      !item ||
      typeof item.key !== "string" ||
      !item.key.startsWith(`${check.code}:`) ||
      itemKeys.has(item.key) ||
      typeof item.source !== "string" ||
      !Object.hasOwn(sources, item.source) ||
      typeof item.textVi !== "string" ||
      typeof item.textEn !== "string" ||
      (item.nextVi != null && typeof item.nextVi !== "string") ||
      (item.nextEn != null && typeof item.nextEn !== "string") ||
      !Array.isArray(item.documents)
    )
      return undefined;
    itemKeys.add(item.key);
    const seen = new Set<string>();
    const documents = item.documents.filter((document) => {
      if (
        !document ||
        typeof document.id !== "string" ||
        !uuid.test(document.id) ||
        typeof document.role !== "string" ||
        !Object.hasOwn(labels, document.role) ||
        !allowedIds.has(document.id) ||
        seen.has(document.id)
      ) {
        return false;
      }
      seen.add(document.id);
      return true;
    });
    items.push({ ...item, documents });
  }
  return { ...group, items };
}
