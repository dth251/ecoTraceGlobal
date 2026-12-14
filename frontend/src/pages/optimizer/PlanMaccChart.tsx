import { useTranslation } from "react-i18next";
import { formatNumber } from "@/lib/format";
import type { PlanResponse } from "@/types/planner";
import { readPlanMacc } from "./planMacc";

export function PlanMaccChart({ plan }: { plan: PlanResponse }) {
  const { t, i18n } = useTranslation();
  const lang = i18n.resolvedLanguage ?? i18n.language;
  const label = (key: string) => t(`optimizer.macc.${key}`);
  const n = (value: number, digits: number) => formatNumber(value, lang, digits);
  const curve = readPlanMacc(plan);
  if (plan.status === "INFEASIBLE") return null;
  if (curve.kind !== "ready") return <p className="text-sm text-slate-600">{label(curve.kind)}</p>;

  const { rows, totalReductionTonnes } = curve;
  const costs = rows.map((row) => row.costPerTonneCo2eVnd);
  const low = Math.min(0, ...costs);
  const high = Math.max(0, ...costs);
  const x = (tonnes: number) => 126 + tonnes / totalReductionTonnes * 482;
  const y = (cost: number) => low === high ? 85 : 16 + (high - cost) / (high - low) * 142;
  const zero = y(0);
  const name = (row: (typeof rows)[number]) => lang.startsWith("en") ? row.nameEn : row.nameVi;

  return <section className="space-y-2" aria-label={label("title")}>
    <h4 className="font-semibold">{label("title")}</h4>
    <p className="text-xs text-slate-600">{label("cost")}</p>
    <svg role="img" aria-label={label("title")} viewBox="0 0 624 185" className="block w-full text-slate-600">
      {[...new Set([high, 0, low])].map((cost) => <text key={cost} x="118" y={y(cost)} dy=".32em"
        textAnchor="end" fill="currentColor" fontSize="13">{n(cost, 0)}</text>)}
      <path d="M126 12V158H608" fill="none" stroke="currentColor" />
      <line x1="126" x2="608" y1={zero} y2={zero} stroke="currentColor" />
      {rows.map((row) => {
        const cost = row.costPerTonneCo2eVnd;
        const left = x(row.startTonnes);
        const width = x(row.endTonnes) - left;
        return <rect key={row.code} x={left} width={width} y={Math.min(zero, y(cost))}
          height={cost === 0 ? 2 : Math.abs(y(cost) - zero)}
          fill={cost <= 0 ? "#047857" : "#2563eb"} stroke="white" strokeWidth="0.35">
          <title>{name(row)} · {n(cost, 0)} · {n(row.annualReductionTonnes, 5)}</title>
        </rect>;
      })}
      <text x="126" y="177" fill="currentColor" fontSize="13">0</text>
      <text x="608" y="177" textAnchor="end" fill="currentColor" fontSize="13">{n(totalReductionTonnes, 5)}</text>
    </svg>
    <p className="text-right text-xs text-slate-600">{label("reduction")}</p>
    <table className="w-full table-fixed border-collapse text-left text-xs">
      <thead><tr className="border-b border-slate-300">
        <th scope="col" className="w-2/5 py-2 pr-2">{label("measure")}</th>
        <th scope="col" className="break-words py-2 pr-2 text-right">{label("reduction")}</th>
        <th scope="col" className="break-words py-2 text-right">{label("cost")}</th>
      </tr></thead>
      <tbody>{rows.map((row) => <tr key={row.code} className="border-b border-slate-200">
        <th scope="row" className="break-words py-2 pr-2 font-medium">{name(row)}</th>
        <td className="break-words py-2 pr-2 text-right tabular-nums">{n(row.annualReductionTonnes, 5)}</td>
        <td className="break-words py-2 text-right tabular-nums">{n(row.costPerTonneCo2eVnd, 0)}</td>
      </tr>)}</tbody>
    </table>
  </section>;
}
