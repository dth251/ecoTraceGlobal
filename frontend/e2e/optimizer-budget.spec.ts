import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { test, expect, type Page } from "@playwright/test";
import type { AuthResponse } from "../src/types/domain";
import type { PlanRequest, PlanResponse } from "../src/types/planner";

const FACILITY = "11111111-1111-4111-8111-111111111111";
const PERIOD = "22222222-2222-4222-8222-222222222222";
const saved = { roofAreaM2: 60, budgetVnd: 100_000_000, targetReductionPct: 10, targetYear: 2030 };
const exactBudget = (page: Page) => page.getByLabel("Ngân sách thử (triệu đồng)", { exact: true });
const result = (page: Page) => page.getByTestId("budget-result");

async function openPlan(page: Page, auth: AuthResponse, facilityId: string, periodId: string) {
  await page.addInitScript(({ auth, facilityId, periodId }) => {
    if (!localStorage.getItem("ecotrace-auth")) {
      localStorage.setItem("ecotrace-auth", JSON.stringify({ state: { ...auth, sessionVersion: 1 }, version: 0 }));
      localStorage.setItem("ecotrace-context", JSON.stringify({ state: { facilityId, periodId }, version: 0 }));
    }
    if (!localStorage.getItem("lang")) localStorage.setItem("lang", "vi");
  }, { auth, facilityId, periodId });
  await page.goto("/optimizer");
  await expect(exactBudget(page)).toHaveValue("100");
}

async function equip(page: Page) {
  await page.getByLabel("Số bộ đèn", { exact: true }).fill("100");
  await page.getByLabel("Số động cơ", { exact: true }).fill("3");
  await page.getByLabel("Công suất mỗi động cơ (kW)", { exact: true }).fill("10");
  await expect(result(page)).toHaveAttribute("data-budget", "100000000");
}

test("uses the budget slider by mouse and keyboard on a narrow screen", async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 812 });
  const requests: number[] = [];
  let releaseOld!: () => void;
  const oldRequest = new Promise<void>((resolve) => { releaseOld = resolve; });
  const auth: AuthResponse = {
    accessToken: "local-fixture", refreshToken: "local-fixture", expiresIn: 900,
    user: { id: FACILITY, fullName: "D3 Test", email: "d3@example.com", role: "OWNER",
      organizationId: FACILITY, organizationName: "D3" },
  };
  await page.route("**/api/v1/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path.endsWith("/facilities")) return route.fulfill({ json: [{ id: FACILITY, name: "D3" }] });
    if (path.endsWith("/periods")) return route.fulfill({ json: [{
      id: PERIOD, facilityId: FACILITY, name: "Năm 2026", startDate: "2026-01-01", endDate: "2026-12-31", status: "OPEN",
    }] });
    if (path.endsWith("/optimizer-constraints")) return route.fulfill({ json: { facilityId: FACILITY, ...saved } });
    if (path.endsWith("/recommendations")) return route.fulfill({ json: [{
      id: "rec", title: "Điện mặt trời đề xuất", type: "SOLAR_ROOFTOP", priority: 1,
      reductionKgPerYear: 200, reductionPercent: 0.02, investmentVnd: null, paybackYears: null,
      rationale: "Ví dụ đề xuất cũ", assumptions: {},
    }] });
    if (path.endsWith("/scenarios/simulate")) {
      return route.fulfill({ json: { baselineCo2e: 1000, projectedCo2e: 800 } });
    }
    if (path.endsWith("/optimizer/plan")) {
      const body = route.request().postDataJSON() as PlanRequest;
      requests.push(body.budgetVnd!);
      if (body.budgetVnd === 40_000_000) {
        await oldRequest;
        await route.fulfill({ status: 503, json: { code: "PLANNER_UNAVAILABLE", message: "Delayed" } }).catch(() => undefined);
        return;
      }
      return route.fulfill({ json: {
        periodId: PERIOD, facilityId: FACILITY, mode: body.mode, basis: body.basis,
        status: "OPTIMAL", budgetVnd: body.budgetVnd, assumption: false, warnings: [], items: [],
        totals: { investmentVnd: 0, unspentVnd: body.budgetVnd, annualSavingVnd: 0, annualReductionKg: 0, roofUsedM2: 0 },
      } });
    }
    return route.fulfill({ json: [] });
  });
  await openPlan(page, auth, FACILITY, PERIOD);
  await expect(result(page)).toHaveAttribute("data-budget", "100000000");
  const slider = page.getByRole("slider", { name: "Thanh ngân sách" });
  await slider.press("Home");
  await expect(result(page)).toHaveAttribute("data-budget", "0");
  await slider.press("ArrowRight");
  await expect(result(page)).toHaveAttribute("data-budget", "100000");
  await slider.press("End");
  await expect(result(page)).toHaveAttribute("data-budget", "200000000");

  await slider.scrollIntoViewIfNeeded();
  const box = (await slider.boundingBox())!;
  await page.mouse.move(box.x + box.width - 7, box.y + box.height / 2);
  await page.mouse.down();
  await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2, { steps: 12 });
  await page.mouse.up();
  await expect(result(page)).not.toHaveAttribute("data-budget", "200000000");
  await expect.poll(() => requests.length).toBe(5);
  await exactBudget(page).fill("99,999999");
  await expect(result(page)).toHaveAttribute("data-budget", "99999999");
  await exactBudget(page).fill("40");
  await expect.poll(() => requests.at(-1)).toBe(40_000_000);
  await exactBudget(page).fill("50");
  await expect(result(page)).toHaveAttribute("data-budget", "50000000");
  releaseOld();
  await expect(page.getByRole("alert")).toHaveCount(0);
  await page.getByRole("button", { name: "Tự điều chỉnh tham số", exact: true }).click();
  await page.getByRole("button", { name: "Chạy mô phỏng", exact: true }).click();
  await expect(page.getByRole("dialog")).toContainText("Dự kiến giảm");
  await page.keyboard.press("Escape");
  await page.getByRole("button", { name: /^en$/i }).click();
  await expect(page.getByRole("heading", { name: "Budget simulator" })).toBeVisible();
  await expect(result(page)).toHaveAttribute("data-budget", "50000000");
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);
  await page.screenshot({ path: test.info().outputPath("budget-mobile-mock.png"), fullPage: true });
});

test("solves the budget plan through PostgreSQL, Spring and FastAPI in Chromium", async ({ page, request }) => {
  test.skip(process.env.D3_LIVE !== "1", "Set D3_LIVE=1 against the isolated test stack");
  test.setTimeout(120_000);
  const api = "/api/v1";
  const reg = await request.post(api + "/auth/register", { data: {
    organizationName: "Xuong soi D3 " + randomUUID(), fullName: "Kiem thu D3",
    email: "d3-" + randomUUID() + "@example.com", password: "D3" + randomUUID(),
  } });
  expect(reg.ok()).toBe(true);
  const auth: AuthResponse = await reg.json();
  const headers = { Authorization: "Bearer " + auth.accessToken };
  const post = async (path: string, data: object) => {
    const response = await request.post(api + path, { headers, data });
    expect(response.ok(), path + " returned " + response.status()).toBe(true);
    return response.json();
  };
  const get = async (path: string) => {
    const response = await request.get(api + path, { headers });
    expect(response.ok(), path).toBe(true);
    return response.json();
  };
  const facility = await post("/facilities", { name: "Xưởng sợi D3", country: "VN", gridRegion: "VN" });
  const period = await post("/periods", {
    facilityId: facility.id, name: "Năm 2026", startDate: "2026-01-01", endDate: "2026-12-31",
  });
  const constraintPath = "/facilities/" + facility.id + "/optimizer-constraints";
  expect((await request.put(api + constraintPath, { headers, data: saved })).ok()).toBe(true);
  const initialSettings = await get(constraintPath);
  await post("/activities", { periodId: period.id, category: "ELECTRICITY", subCategory: "GRID",
    quantity: 400000, unit: "kWh", activityDate: "2026-12-31" });
  const summaryPath = "/periods/" + period.id + "/summary";
  const initialSummary = await get(summaryPath);
  expect(initialSummary.totalCo2eKg).toBe(247480);
  const options = await get("/optimizer/options");
  expect(options.filter((item: { code: string }) => item.code !== "BIOMASS_BOILER").map(
    (item: { code: string; capexPerUnitVnd: number; annualCo2eReductionKgPerUnit: number; annualSavingPerUnitVnd: number }) =>
      [item.code, item.capexPerUnitVnd, item.annualCo2eReductionKgPerUnit, item.annualSavingPerUnitVnd],
  )).toEqual([
    ["LED_LIGHTING", 300000, 66.8196, 197964],
    ["SOLAR_ROOFTOP", 9500000, 804.31, 2382900],
    ["VFD_MOTOR", 1700000, 494.96, 1466400],
  ]);
  const body: PlanRequest = { facilityId: facility.id, basis: "INVENTORY", mode: "MAX_REDUCTION",
    budgetVnd: 100_000_000, roofAreaM2: 60, ledCount: 100, motorCount: 3, motorKwEach: 10, oilBoilerTph: 0 };
  const planPath = "/periods/" + period.id + "/optimizer/plan";
  const maximum: PlanResponse = await post(planPath, body);
  expect(maximum).toMatchObject({ status: "OPTIMAL", targetMet: false, totals: { annualReductionKg: 23139.38 } });
  const minimum: PlanResponse = await post(planPath, { ...body, mode: "MIN_COST", budgetVnd: undefined });
  expect(minimum).toMatchObject({ status: "OPTIMAL", targetMet: true, totals: { investmentVnd: 119000000 } });
  const impossible = await post(planPath, { ...body, mode: "MIN_COST" });
  expect(impossible).toMatchObject({ status: "INFEASIBLE", targetMet: false });
  expect(impossible.totals).toBeUndefined();

  const fixtureUrl = new URL("../../ai-service/tests/fixtures/d3/budgets.json", import.meta.url);
  const cases = JSON.parse(readFileSync(fixtureUrl, "utf8")) as {
    budgetVnd: number; led: number; motors: number; solarKwp: number; investmentVnd: number;
    reductionMicroKg: number; savingVnd: number;
  }[];
  let posts = 0;
  let puts = 0;
  page.on("request", (req) => {
    if (req.url().endsWith("/optimizer/plan") && req.method() === "POST") posts++;
    if (new URL(req.url()).pathname.startsWith(api) && req.method() === "PUT") puts++;
  });

  await page.setViewportSize({ width: 1366, height: 768 });
  await openPlan(page, auth, facility.id, period.id);
  await equip(page);
  for (const entry of cases) {
    const responsePromise = page.waitForResponse((response) =>
      response.url().endsWith("/optimizer/plan") && response.request().method() === "POST"
      && response.request().postDataJSON().budgetVnd === entry.budgetVnd);
    await exactBudget(page).fill(String(entry.budgetVnd / 1_000_000));
    const response = await responsePromise;
    expect(response.ok()).toBe(true);
    const data: PlanResponse = await response.json();
    expect(data).toMatchObject({ status: "OPTIMAL", totals: {
      investmentVnd: entry.investmentVnd, annualReductionKg: entry.reductionMicroKg / 1_000_000,
      annualSavingVnd: entry.savingVnd,
    } });
    expect(data.items.map(({ code, lots }) => [code, lots])).toEqual([
      ["LED_LIGHTING", entry.led], ["SOLAR_ROOFTOP", entry.solarKwp], ["VFD_MOTOR", entry.motors],
    ].filter(([, lots]) => lots !== 0));
    await expect(result(page)).toHaveAttribute("data-budget", String(entry.budgetVnd));
    if (entry.budgetVnd === 100_000_000) {
      await expect(result(page)).toContainText("23,14 tấn CO₂e/năm");
      await page.screenshot({ path: test.info().outputPath("d3-budget-100m.png"), fullPage: true });
    }
  }
  await exactBudget(page).fill("100");
  await expect(result(page)).toHaveAttribute("data-budget", "100000000");
  await page.getByLabel("Mái (m²)", { exact: true }).fill("0");
  await expect(result(page).locator("dl")).toContainText("19.000.000 đồng");
  await expect(result(page).locator("[data-option='SOLAR_ROOFTOP']")).toHaveCount(0);
  await page.getByLabel("Mái (m²)", { exact: true }).fill("60");
  await expect(result(page).locator("[data-option='SOLAR_ROOFTOP']")).toHaveAttribute("data-lots", "2");

  await exactBudget(page).evaluate((input) => {
    input.addEventListener("input", () => {
      input.setAttribute("data-d3-input-time", String(performance.now()));
    });
  });

  const uiTimes: number[] = [];
  const postTimes: number[] = [];
  for (const [index, millions] of [50, 100, ...Array.from({ length: 4 }, () => [50, 100, 120, 200, 0]).flat()].entries()) {
    const budget = millions * 1_000_000;
    const responsePromise = page.waitForResponse((rsp) => rsp.url().endsWith("/optimizer/plan")
      && rsp.request().method() === "POST" && rsp.request().postDataJSON().budgetVnd === budget);
    await exactBudget(page).fill(String(millions));
    const start = Number(await exactBudget(page).getAttribute("data-d3-input-time"));
    const response = await responsePromise;
    expect(response.ok()).toBe(true);
    const shown = await page.waitForFunction((expected) => {
      const node = document.querySelector("[data-testid='budget-result']");
      return node?.getAttribute("data-budget") === expected ? performance.now() : false;
    }, String(budget));
    if (index > 1) {
      const timing = response.request().timing();
      uiTimes.push((await shown.jsonValue() as number) - start);
      postTimes.push(timing.responseEnd);
    }
    await shown.dispose();
  }
  const stats = (ms: number[]) => {
    const sorted = [...ms].sort((a, b) => a - b);
    return { p50: Math.round(sorted[9]), p95: Math.round(sorted[18]) };
  };

  await page.setViewportSize({ width: 375, height: 812 });
  await page.getByRole("slider", { name: "Thanh ngân sách" }).press("End");
  await expect(result(page)).toHaveAttribute("data-budget", "200000000");
  await expect(result(page)).toContainText("29,57 tấn CO₂e/năm");
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);
  await page.screenshot({ path: test.info().outputPath("d3-budget-200m-mobile.png"), fullPage: true });

  const slider = page.getByRole("slider", { name: "Thanh ngân sách" });
  await slider.scrollIntoViewIfNeeded();
  const box = (await slider.boundingBox())!;
  const draggedPlan = page.waitForResponse((rsp) => rsp.url().endsWith("/optimizer/plan")
    && rsp.request().method() === "POST" && rsp.request().postDataJSON().budgetVnd < 200_000_000);
  await page.mouse.move(box.x + box.width - 7, box.y + box.height / 2);
  await page.mouse.down();
  await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2, { steps: 12 });
  await page.mouse.up();
  const dragResponse = await draggedPlan;
  expect(dragResponse.ok()).toBe(true);
  const dragged: PlanResponse = await dragResponse.json();
  expect(dragged.totals!.investmentVnd).toBeLessThanOrEqual(dragged.budgetVnd!);
  await expect(result(page)).toHaveAttribute("data-budget", String(dragged.budgetVnd));

  await page.reload();
  await expect(exactBudget(page)).toHaveValue("100");
  expect(await get(constraintPath)).toEqual(initialSettings);
  expect(await get(summaryPath)).toEqual(initialSummary);
  expect(puts).toBe(0);
  console.log("D3_LIVE_METRICS " + JSON.stringify({ samples: uiTimes.length, ui: stats(uiTimes), post: stats(postTimes), posts, puts }));
});
