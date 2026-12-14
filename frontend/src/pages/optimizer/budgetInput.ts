const MILLION = 1_000_000;
export const BUDGET_LIMIT = 10_000_000_000_000;

export const budgetScales = [
  200, 500, 1_000, 2_000, 5_000, 10_000, 20_000, 50_000, 100_000, 200_000,
  500_000, 1_000_000, 2_000_000, 5_000_000, 10_000_000,
].map((millions) => millions * MILLION);

export function parseBudget(text: string): number | null {
  const match = /^(\d+)(?:[.,](\d{1,6}))?$/.exec(text.trim());
  if (!match) return null;
  const vnd = BigInt(match[1] + (match[2] ?? "").padEnd(6, "0"));
  return vnd <= BigInt(BUDGET_LIMIT) ? Number(vnd) : null;
}

export function budgetText(vnd: number, lang: string): string {
  const whole = Math.floor(vnd / MILLION);
  const fraction = String(vnd % MILLION).padStart(6, "0").replace(/0+$/, "");
  const separator = lang.startsWith("en") ? "." : ",";
  return fraction ? whole + separator + fraction : String(whole);
}

export function parseEquipment(text: string, max: number, decimals: number): number | null {
  const match = /^(\d+)(?:[.,](\d+))?$/.exec(text.trim());
  if (!match || (match[2]?.length ?? 0) > decimals) return null;
  const n = Number(text.trim().replace(",", "."));
  return Number.isFinite(n) && n <= max ? n : null;
}

export function scaleFor(budget: number): number {
  return budgetScales.findIndex((cap) => cap >= budget);
}

export function parseReductionTarget(text: string): number | null {
  const target = parseEquipment(text, 100, 2);
  return target !== null && target > 0 ? target : null;
}

export function rangeBudget(current: number, max: number, key?: string): number {
  const step = max / 2000;
  const rounded = Math.round(current / step) * step;
  let next = rounded;
  if (key === "ArrowUp" || key === "ArrowRight") next = Math.floor(current / step) * step + step;
  if (key === "ArrowDown" || key === "ArrowLeft") next = Math.ceil(current / step) * step - step;
  if (key === "Home") next = 0;
  if (key === "End") next = max;
  return Math.max(0, Math.min(max, next));
}

export function fullMonths(startDate: string, endDate: string): number | null {
  if (!/^\d{4}-\d{2}-01$/.test(startDate) || !/^\d{4}-\d{2}-\d{2}$/.test(endDate)) return null;
  const start = new Date(startDate + "T00:00:00Z");
  const next = new Date(endDate + "T00:00:00Z");
  next.setUTCDate(next.getUTCDate() + 1);
  const months = (next.getUTCFullYear() - start.getUTCFullYear()) * 12 + next.getUTCMonth() - start.getUTCMonth();
  return next.getUTCDate() === 1 && months >= 1 && months <= 12 ? months : null;
}
