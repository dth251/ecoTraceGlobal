import { expect, it } from "vitest";
import { createElement } from "react";
import { render, within } from "@testing-library/react";
import { PlanMaccChart } from "@/pages/optimizer/PlanMaccChart";
import { readPlanMacc } from "@/pages/optimizer/planMacc";
import type { MaccBar, PlanItem, PlanResponse } from "@/types/planner";

const shared = { roofUsedM2: 0, assumption: true, assumptions: "Giả định V15", source: "Danh mục V15" };
const led: PlanItem = {
  ...shared, code: "LED_LIGHTING", nameVi: "Đèn LED", nameEn: "LED lights", unit: "bộ đèn",
  lots: 100, units: 100, investmentVnd: 30_000_000, annualSavingVnd: 19_796_400, annualReductionKg: 6681.96,
};
const solar: PlanItem = {
  ...shared, code: "SOLAR_ROOFTOP", nameVi: "Điện mặt trời", nameEn: "Rooftop solar", unit: "kWp",
  lots: 2, units: 2, investmentVnd: 19_000_000, annualSavingVnd: 4_765_800, annualReductionKg: 1608.62, roofUsedM2: 12,
};
const motor: PlanItem = {
  ...shared, code: "VFD_MOTOR", nameVi: "Biến tần", nameEn: "Variable frequency drive", unit: "kW động cơ",
  lots: 3, units: 30, investmentVnd: 51_000_000, annualSavingVnd: 43_992_000, annualReductionKg: 14848.8,
};

const bars: MaccBar[] = [
  { code: "VFD_MOTOR", lifetimeYears: 10, annualReductionTonnes: 14.8488, startTonnes: 0, endTonnes: 14.8488,
    costPerTonneCo2eVnd: -2_619_202, simplePaybackYears: 1.16 },
  { code: "LED_LIGHTING", lifetimeYears: 10, annualReductionTonnes: 6.68196, startTonnes: 14.8488, endTonnes: 21.53076,
    costPerTonneCo2eVnd: -2_513_694, simplePaybackYears: 1.52 },
  { code: "SOLAR_ROOFTOP", lifetimeYears: 25, annualReductionTonnes: 1.60862, startTonnes: 21.53076, endTonnes: 23.13938,
    costPerTonneCo2eVnd: -2_490_209, simplePaybackYears: 3.99 },
];
const totals = {
  investmentVnd: 100_000_000, unspentVnd: 0, annualSavingVnd: 68_554_200, annualReductionKg: 23139.38,
  roofUsedM2: 12, simplePaybackYears: 1.46, remainingKg: 224340.62, reductionPct: 9.35,
};
const example: PlanResponse = {
  periodId: "period", facilityId: "facility", status: "OPTIMAL", basis: "INVENTORY", mode: "MAX_REDUCTION",
  budgetVnd: 100_000_000, roofAreaM2: 60, targetMet: false, assumption: true, warnings: [{ code: "ASSUMED_DATA" }],
  items: [led, solar, motor], totals, macc: { status: "READY", bars, totalReductionTonnes: 23.13938 },
};
const empty: PlanResponse = {
  ...example, budgetVnd: 0, items: [], totals: {
    investmentVnd: 0, unspentVnd: 0, annualSavingVnd: 0, annualReductionKg: 0, roofUsedM2: 0,
  }, macc: { status: "READY", bars: [], totalReductionTonnes: 0 },
};
const infeasible = { ...empty, status: "INFEASIBLE", mode: "MIN_COST", totals: undefined, macc: undefined } as const;

function withBars(changedBars: unknown[], total = 23.13938): PlanResponse {
  return { ...example, macc: { status: "READY", bars: changedBars as MaccBar[], totalReductionTonnes: total } };
}

it("plots cumulative widths and signed costs for the 100-million plan", () => {
  const plan = withBars([...bars.slice(0, 2), { ...bars[2], costPerTonneCo2eVnd: 0 }]);
  const view = render(createElement(PlanMaccChart, { plan }));
  const svg = view.getByRole("img");
  const [motorBar, ledBar, zeroBar] = Array.from(svg.querySelectorAll("rect"));
  const zero = Number(svg.querySelector("line")?.getAttribute("y1"));
  expect(Number(motorBar.getAttribute("width"))).toBeGreaterThan(Number(ledBar.getAttribute("width")));
  expect(Number(motorBar.getAttribute("y"))).toBe(zero);
  expect(Number(motorBar.getAttribute("height"))).toBeGreaterThan(0);
  expect(Number(zeroBar.getAttribute("height"))).toBe(2);
  expect(within(view.getByRole("table")).getAllByRole("row")).toHaveLength(4);
  expect(svg).toHaveTextContent(/23[,.]13938/);

  view.rerender(createElement(PlanMaccChart, { plan: { ...example, macc: { status: "OUT_OF_RANGE", bars: [] } } }));
  expect(view.queryByRole("img")).not.toBeInTheDocument();
  expect(view.container).toHaveTextContent(/vượt phạm vi|out of range/i);
  view.rerender(createElement(PlanMaccChart, { plan: infeasible }));
  expect(view.container).toBeEmptyDOMElement();
});

it("joins the 100-million plan by code and preserves the server order and source data", () => {
  const input = withBars([Object.freeze({ ...bars[0], nameVi: "Sai", source: "Sai", annualSavingVnd: -1 }), ...bars.slice(1)]);
  Object.freeze(input.items);
  Object.freeze(input.macc!.bars);
  Object.freeze(input.macc);
  Object.freeze(input);

  const view = readPlanMacc(input);
  expect(view).toEqual({
    kind: "ready", rows: [{ ...motor, ...bars[0] }, { ...led, ...bars[1] }, { ...solar, ...bars[2] }],
    totalReductionTonnes: 23.13938,
  });
  expect(input.totals?.simplePaybackYears).toBe(1.46);
  expect(input.items.map(({ code }) => code)).toEqual(["LED_LIGHTING", "SOLAR_ROOFTOP", "VFD_MOTOR"]);
});

it.each([
  ["ready", { ...example, status: "FEASIBLE" }],
  ["unavailable", { ...example, macc: undefined }],
  ["unavailable", { ...example, macc: null }],
  ["empty", empty],
  ["infeasible", infeasible],
  ["infeasible", { ...infeasible, totals: null, macc: null }],
  ["out-of-range", { ...example, macc: { status: "OUT_OF_RANGE", bars: [] } }],
  ["invalid", { ...infeasible, macc: empty.macc }],
  ["invalid", { ...infeasible, totals }],
  ["invalid", { ...infeasible, items: [led] }],
  ["invalid", { ...empty, totals: { ...totals, annualReductionKg: 0.00000000001 } }],
  ["invalid", { ...empty, macc: { status: "READY", bars: [], totalReductionTonnes: 0.00000000001 } }],
  ["invalid", { ...empty, macc: { status: "OUT_OF_RANGE", bars: [] } }],
  ["invalid", { ...example, macc: { status: "OUT_OF_RANGE", bars: [], totalReductionTonnes: 0 } }],
  ["invalid", { ...example, macc: { status: "OUT_OF_RANGE", bars: [bars[0]] } }],
  ["invalid", { ...example, macc: { status: "UNKNOWN", bars: [] } }],
  ["invalid", { ...example, macc: { status: "READY", bars: null, totalReductionTonnes: 23.13938 } }],
  ["invalid", { ...example, macc: true }],
  ["invalid", { ...example, totals: null }],
  ["invalid", { ...example, totals: { ...totals, annualReductionKg: "23139.38" } }],
  ["invalid", { ...example, totals: { ...totals, annualReductionKg: -1 } }],
  ["invalid", { ...example, items: [null, solar, motor] }],
  ["invalid", { ...example, items: [{ ...led, code: " " }, solar, motor] }],
  ["invalid", { ...example, items: [{ ...led, annualReductionKg: 0 }, solar, motor] }],
  ["invalid", { ...example, items: [{ ...led, annualReductionKg: NaN }, solar, motor] }],
  ["invalid", { ...example, items: [{ ...led, annualSavingVnd: Infinity }, solar, motor] }],
  ["invalid", { ...example, items: [led, led, motor] }],
] as const)("returns %s for dataset %#", (kind, plan) => {
  expect(readPlanMacc(plan as unknown as PlanResponse).kind).toBe(kind);
});

it.each([
  ["missing column", bars.slice(1)],
  ["extra column", [...bars, bars[0]]],
  ["unknown solution", [{ ...bars[0], code: "OTHER" }, bars[1], bars[2]]],
  ["duplicate solution", [bars[0], bars[0], bars[2]]],
  ["null column", [null, bars[1], bars[2]]],
  ["reverse order", [...bars].reverse()],
  ["unsafe cost", [{ ...bars[0], costPerTonneCo2eVnd: Number.MIN_SAFE_INTEGER - 1 }, bars[1], bars[2]]],
  ["noninteger cost", [{ ...bars[0], costPerTonneCo2eVnd: -2_619_202.25 }, bars[1], bars[2]]],
  ["string cost", [{ ...bars[0], costPerTonneCo2eVnd: "-2619202" }, bars[1], bars[2]]],
  ["NaN cost", [{ ...bars[0], costPerTonneCo2eVnd: NaN }, bars[1], bars[2]]],
  ["nonpositive lifetime", [{ ...bars[0], lifetimeYears: 0 }, bars[1], bars[2]]],
  ["fractional lifetime", [{ ...bars[0], lifetimeYears: 10.5 }, bars[1], bars[2]]],
  ["missing payback", [{ ...bars[0], simplePaybackYears: undefined }, bars[1], bars[2]]],
  ["negative payback", [{ ...bars[0], simplePaybackYears: -1 }, bars[1], bars[2]]],
  ["infinite payback", [{ ...bars[0], simplePaybackYears: Infinity }, bars[1], bars[2]]],
  ["zero width", [{ ...bars[0], annualReductionTonnes: 0 }, bars[1], bars[2]]],
  ["infinite width", [{ ...bars[0], annualReductionTonnes: Infinity }, bars[1], bars[2]]],
  ["width disagrees with D3", [{ ...bars[0], annualReductionTonnes: 14, endTonnes: 14 }, bars[1], bars[2]]],
  ["nonzero origin", [{ ...bars[0], startTonnes: 1e-16 }, bars[1], bars[2]]],
  ["gap", [bars[0], { ...bars[1], startTonnes: 15, endTonnes: 21.68196 }, bars[2]]],
  ["overlap", [bars[0], { ...bars[1], startTonnes: 14.5, endTonnes: 21.18196 }, bars[2]]],
  ["collapsed column", [bars[0], { ...bars[1], endTonnes: bars[1].startTonnes }, bars[2]]],
  ["wrong endpoint", [bars[0], bars[1], { ...bars[2], endTonnes: 24 }]],
])("rejects %s", (_label, changedBars) => {
  expect(readPlanMacc(withBars(changedBars))).toEqual({ kind: "invalid" });
});

it("rejects totals that disagree with D3 or with the final column", () => {
  expect(readPlanMacc(withBars(bars, 23.14))).toEqual({ kind: "invalid" });
  const wrongTotal = withBars(bars, 30);
  wrongTotal.totals = { ...totals, annualReductionKg: 30_000 };
  expect(readPlanMacc(wrongTotal)).toEqual({ kind: "invalid" });
});

it.each([0, -100])("supports missing payback when annual savings are %s", (saving) => {
  const plan = withBars([{ ...bars[0], simplePaybackYears: undefined }, bars[1], bars[2]]);
  plan.items = [led, solar, { ...motor, annualSavingVnd: saving }];
  expect(readPlanMacc(plan)).toMatchObject({ kind: "ready", rows: [{ simplePaybackYears: undefined }, bars[1], bars[2]] });
  expect(readPlanMacc({ ...example, items: plan.items })).toEqual({ kind: "invalid" });
});

it("keeps zero payback and zero cost", () => {
  const single = { ...bars[0], simplePaybackYears: 0, costPerTonneCo2eVnd: 0 };
  const plan = {
    ...withBars([single], single.annualReductionTonnes),
    items: [{ ...motor, investmentVnd: 0 }], totals: { ...totals, annualReductionKg: motor.annualReductionKg },
  };
  expect(readPlanMacc(plan)).toMatchObject({ kind: "ready", rows: [{ simplePaybackYears: 0, costPerTonneCo2eVnd: 0 }] });
});

it("accepts decimal accumulation and checks the code order when costs tie", () => {
  const ledBar = { ...bars[1], startTonnes: 0, endTonnes: 0.1, annualReductionTonnes: 0.1, costPerTonneCo2eVnd: 0 };
  const solarBar = { ...bars[2], startTonnes: 0.1, endTonnes: 0.1 + 0.2, annualReductionTonnes: 0.2, costPerTonneCo2eVnd: 0 };
  const plan = {
    ...withBars([ledBar, solarBar], 0.3),
    items: [{ ...led, annualReductionKg: 100 }, { ...solar, annualReductionKg: 200 }],
    totals: { ...totals, annualReductionKg: 300 },
  };
  expect(readPlanMacc(plan)).toMatchObject({ kind: "ready", totalReductionTonnes: 0.3 });

  const reversed = withBars([
    { ...solarBar, startTonnes: 0, endTonnes: 0.2 },
    { ...ledBar, startTonnes: 0.2, endTonnes: 0.2 + 0.1 },
  ], 0.3);
  expect(readPlanMacc({ ...reversed, items: plan.items, totals: plan.totals })).toEqual({ kind: "invalid" });
});

it("preserves a tiny column and the minimum safe integer cost", () => {
  const width = 0.00000001;
  const single = {
    ...bars[0], annualReductionTonnes: width, endTonnes: width, costPerTonneCo2eVnd: Number.MIN_SAFE_INTEGER,
  };
  const plan = {
    ...withBars([single], width),
    items: [{ ...motor, annualReductionKg: 0.00001 }], totals: { ...totals, annualReductionKg: 0.00001 },
  };
  expect(readPlanMacc(plan)).toMatchObject({ kind: "ready", totalReductionTonnes: width, rows: [single] });
});
