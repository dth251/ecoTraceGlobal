import type { MaccBar, PlanItem, PlanResponse } from "../../types/planner";

export type MaccRow = MaccBar & PlanItem;

export type PlanMaccView =
  | { kind: "ready"; rows: MaccRow[]; totalReductionTonnes: number }
  | { kind: "empty" | "infeasible" | "unavailable" | "out-of-range" | "invalid" };

const invalid = { kind: "invalid" } as const;

function isFiniteNumber(value: unknown): value is number {
  return typeof value === "number" && Number.isFinite(value);
}

function nearlyEqual(a: number, b: number): boolean {
  return Number.isFinite(b) && Math.abs(a - b) <= 8 * Number.EPSILON * Math.max(1, Math.abs(a), Math.abs(b));
}

export function readPlanMacc(plan: PlanResponse): PlanMaccView {
  const { status, items, totals, macc } = plan;
  if (!Array.isArray(items)) return invalid;
  if (status === "INFEASIBLE") {
    return macc == null && totals == null && items.length === 0 ? { kind: "infeasible" } : invalid;
  }
  if (status !== "OPTIMAL" && status !== "FEASIBLE") return invalid;
  if (macc == null) return { kind: "unavailable" };

  const annualReductionKg = totals?.annualReductionKg;
  if (typeof macc !== "object" || !Array.isArray(macc.bars)
    || !isFiniteNumber(annualReductionKg) || annualReductionKg < 0) {
    return invalid;
  }
  if (macc.status === "OUT_OF_RANGE") {
    return macc.bars.length === 0 && macc.totalReductionTonnes === undefined && items.length > 0
      ? { kind: "out-of-range" }
      : invalid;
  }

  const { bars, totalReductionTonnes } = macc;
  if (macc.status !== "READY" || bars.length !== items.length || !isFiniteNumber(totalReductionTonnes)) {
    return invalid;
  }
  if (items.length === 0) {
    return annualReductionKg === 0 && totalReductionTonnes === 0 ? { kind: "empty" } : invalid;
  }
  if (annualReductionKg <= 0 || totalReductionTonnes <= 0 || !nearlyEqual(totalReductionTonnes, annualReductionKg / 1000)) {
    return invalid;
  }

  const itemsByCode = new Map<string, PlanItem>();
  for (const item of items) {
    if (typeof item?.code !== "string" || !item.code.trim() || itemsByCode.has(item.code)
      || !isFiniteNumber(item.annualReductionKg) || item.annualReductionKg <= 0
      || !isFiniteNumber(item.annualSavingVnd)) {
      return invalid;
    }
    itemsByCode.set(item.code, item);
  }

  const rows: MaccRow[] = [];
  for (const bar of bars) {
    if (bar == null || typeof bar !== "object") return invalid;
    const { code, lifetimeYears, annualReductionTonnes, startTonnes, endTonnes, costPerTonneCo2eVnd, simplePaybackYears } = bar;
    const item = itemsByCode.get(code);
    if (!item || !Number.isInteger(lifetimeYears) || lifetimeYears <= 0 || !Number.isSafeInteger(costPerTonneCo2eVnd)) {
      return invalid;
    }
    if (item.annualSavingVnd > 0 ? !isFiniteNumber(simplePaybackYears) || simplePaybackYears < 0 : simplePaybackYears != null) {
      return invalid;
    }

    const previous = rows.at(-1);
    if (!isFiniteNumber(annualReductionTonnes) || annualReductionTonnes <= 0
      || !isFiniteNumber(startTonnes) || startTonnes < 0
      || !isFiniteNumber(endTonnes) || endTonnes <= startTonnes
      || !nearlyEqual(endTonnes, startTonnes + annualReductionTonnes)
      || !nearlyEqual(annualReductionTonnes, item.annualReductionKg / 1000)) {
      return invalid;
    }
    if (previous) {
      const previousCost = previous.costPerTonneCo2eVnd;
      if (!nearlyEqual(startTonnes, previous.endTonnes)
        || costPerTonneCo2eVnd < previousCost
        || (costPerTonneCo2eVnd === previousCost && code <= previous.code)) {
        return invalid;
      }
    } else if (startTonnes !== 0) {
      return invalid;
    }

    itemsByCode.delete(code);
    rows.push({ ...item, lifetimeYears, annualReductionTonnes, startTonnes, endTonnes, costPerTonneCo2eVnd, simplePaybackYears });
  }

  return nearlyEqual(totalReductionTonnes, rows[rows.length - 1].endTonnes)
    ? { kind: "ready", rows, totalReductionTonnes }
    : invalid;
}
