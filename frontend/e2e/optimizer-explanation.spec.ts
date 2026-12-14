import { randomInt, randomUUID } from "node:crypto";
import { readFileSync, writeFileSync } from "node:fs";
import { expect, test, type APIRequestContext, type Page, type Request as BrowserRequest } from "@playwright/test";
import type { AuthResponse } from "../src/types/domain";
import type { ExplainedPlan, PlanRequest, PlanResponse } from "../src/types/planner";

const api = "/api/v1";
const planRequest = readFixture<PlanRequest>("d6/plan-request.json");
const sample = readFixture<ExplainedPlan>("d6/explained-100m.json");
const saved = { roofAreaM2: 60, budgetVnd: 100_000_000, targetReductionPct: 10, targetYear: 2030 };
const panel = (page: Page) => page.getByTestId("plan-explanation");
const simulation = (page: Page) => page.getByTestId("budget-result");
const open = (page: Page, name = "Giải thích kế hoạch") => panel(page).getByRole("button", { name, exact: true });
const budget = (page: Page) => page.getByLabel("Ngân sách thử (triệu đồng)", { exact: true });
const scenario = (req: BrowserRequest, suffix: string) =>
  req.method() === "POST" && new URL(req.url()).pathname.endsWith(suffix);
const activeSource = (page: Page, source: string) => panel(page).locator(`[data-source="${source}"]`);
const debug = process.env.PWDEBUG === "1";

test.use({ trace: "off" });

interface BudgetCase {
  budgetVnd: number;
  led: number;
  motors: number;
  solarKwp: number;
  investmentVnd: number;
  reductionMicroKg: number;
  savingVnd: number;
}

function readFixture<T>(name: string): T {
  return JSON.parse(readFileSync(new URL("../../ai-service/tests/fixtures/" + name, import.meta.url), "utf8")) as T;
}

async function openSimulation(page: Page, auth: AuthResponse, facilityId: string, periodId: string) {
  await page.addInitScript(({ auth, facilityId, periodId }) => {
    localStorage.setItem("ecotrace-auth", JSON.stringify({ state: { ...auth, sessionVersion: 1 }, version: 0 }));
    localStorage.setItem("ecotrace-context", JSON.stringify({ state: { facilityId, periodId }, version: 0 }));
    localStorage.setItem("lang", "vi");
  }, { auth, facilityId, periodId });
  await page.setViewportSize({ width: 1366, height: 768 });
  await page.goto("/optimizer");
  await expect(budget(page)).toHaveValue("100");
  await page.getByLabel("Số bộ đèn", { exact: true }).fill("100");
  await page.getByLabel("Số động cơ", { exact: true }).fill("3");
  await page.getByLabel("Công suất mỗi động cơ (kW)", { exact: true }).fill("10");
  await expect(simulation(page)).toHaveAttribute("data-budget", "100000000");
  await expect(open(page)).toBeVisible();
}

async function noOverflow(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);
  expect(await panel(page).evaluate((node) => node.scrollWidth <= node.clientWidth)).toBe(true);
}

async function language(page: Page, locale: "en" | "vi") {
  await page.getByRole("button", { name: new RegExp(`^${locale}$`, "i") }).click();
}

test("D6 browser with simulated responses", async ({ page }) => {
  const { facilityId, periodId } = sample.plan;
  const auth: AuthResponse = {
    accessToken: "local-fixture", refreshToken: "local-fixture", expiresIn: 900,
    user: { id: facilityId, fullName: "D6 Fixture", email: "d6@example.test", role: "OWNER",
      organizationId: facilityId, organizationName: "D6 Fixture" },
  };
  const calls: PlanRequest[] = [];
  let release!: () => void;
  const waiting = new Promise<void>((resolve) => { release = resolve; });
  const plan = (body: PlanRequest) => ({ ...sample.plan, budgetVnd: body.budgetVnd });
  await page.route("**/api/v1/**", async (route) => {
    const req = route.request();
    const path = new URL(req.url()).pathname;
    if (path.endsWith("/facilities")) return route.fulfill({ json: [{ id: facilityId, name: "D6 Fixture" }] });
    if (path.endsWith("/periods")) return route.fulfill({ json: [{
      id: periodId, facilityId, name: "2026", startDate: "2026-01-01", endDate: "2026-12-31", status: "OPEN",
    }] });
    if (path.endsWith("/optimizer-constraints")) return route.fulfill({ json: { facilityId, ...saved } });
    if (scenario(req, "/optimizer/plan")) return route.fulfill({ json: plan(req.postDataJSON()) });
    if (scenario(req, "/optimizer/plan/explanation")) {
      const body = req.postDataJSON() as PlanRequest;
      calls.push(body);
      if (calls.length === 1) {
        return route.fulfill({ json: { ...sample, plan: { ...plan(body), targetMet: true } } });
      }
      if (calls.length === 2) {
        return route.fulfill({ status: 502, json: { code: "PLANNER_UPSTREAM_ERROR", message: "Simulated error" } });
      }
      if (calls.length === 3) {
        await waiting;
        return route.fulfill({ json: { ...sample, plan: plan(body) } }).catch(() => undefined);
      }
      return route.fulfill({ json: {
        ...sample, plan: plan(body), explanation: { ...sample.explanation, source: "FALLBACK" },
      } });
    }
    return route.fulfill({ json: [] });
  });

  await openSimulation(page, auth, facilityId, periodId);
  expect(calls).toHaveLength(0);
  await expect.poll(() => budget(page).inputValue()).toBe("100");
  await open(page).press("Enter");
  await expect(panel(page).getByRole("status")).toContainText("Kế hoạch đã thay đổi");
  await expect(panel(page).locator("[data-source]")).toHaveCount(0);
  const nextPlan = page.waitForResponse((res) => scenario(res.request(), "/optimizer/plan"));
  await open(page, "Tính lại kế hoạch").press("Space");
  await nextPlan;
  await expect(simulation(page)).toHaveAttribute("data-budget", "100000000");
  expect(calls).toHaveLength(1);

  await open(page).click();
  await expect(panel(page).getByRole("alert")).toContainText("Chưa thể tải giải thích");
  await expect(simulation(page)).toBeVisible();

  await page.clock.install();
  await open(page, "Thử lại").click();
  await expect.poll(() => calls.length).toBe(3);
  await expect(panel(page).getByRole("status")).toContainText("Đang chuẩn bị giải thích");
  await page.clock.fastForward(15_001);
  await expect(panel(page).getByRole("alert")).toContainText("Chưa thể tải giải thích");
  release();
  await open(page, "Thử lại").click();
  await expect(activeSource(page, "FALLBACK")).toHaveText("Diễn giải dự phòng");
  await expect(panel(page).getByText(/23,14 tấn/)).toBeVisible();
  await noOverflow(page);

  await open(page, "Thu gọn").press("Enter");
  await expect(open(page, "Xem lại giải thích")).toBeFocused();
  await open(page, "Xem lại giải thích").press("Space");
  await language(page, "en");
  await expect(activeSource(page, "FALLBACK")).toHaveText("Fallback explanation");
  await expect(panel(page).getByText(/23\.14 t CO₂e/)).toBeVisible();
  await language(page, "vi");
  expect(calls).toHaveLength(4);

  await budget(page).fill("50");
  await page.clock.runFor(400);
  await expect(simulation(page)).toHaveAttribute("data-budget", "50000000");
  await expect(panel(page).locator("[data-source]")).toHaveCount(0);
  await budget(page).fill("100");
  await page.clock.runFor(400);
  await expect(simulation(page)).toHaveAttribute("data-budget", "100000000");
  await expect(open(page)).toBeVisible();
  expect(calls).toHaveLength(4);
  await open(page).click({ clickCount: 2 });
  await expect(activeSource(page, "FALLBACK")).toBeVisible();
  expect(calls).toHaveLength(5);
  await page.setViewportSize({ width: 375, height: 812 });
  await noOverflow(page);
  await panel(page).screenshot({ path: test.info().outputPath("d6-fallback-mobile.png") });
});

async function setupLive(request: APIRequestContext) {
  const reg = await request.post(api + "/auth/register", { data: {
    organizationName: "Xưởng D6", fullName: "Kiểm thử D6", email: "d6-" + randomUUID() + "@example.test",
    password: randomUUID() + randomInt(10) + String.fromCharCode(randomInt(97, 123)),
  } });
  expect(reg.ok(), "register test organization").toBeTruthy();
  const auth: AuthResponse = await reg.json();
  const headers = { Authorization: "Bearer " + auth.accessToken };
  async function get(path: string) {
    const res = await request.get(api + path, { headers });
    expect(res.ok(), "GET " + path).toBeTruthy();
    return res.json();
  }
  async function send(path: string, data: object, status = 200) {
    const response = await request.post(api + path, { data, headers });
    expect(response.status(), "POST " + path).toBe(status);
    return response.json();
  }
  const facility = await send("/facilities", { name: "Xưởng sợi D6", country: "VN", gridRegion: "VN" }, 201);
  const period = await send("/periods", {
    facilityId: facility.id, name: "Năm 2026", startDate: "2026-01-01", endDate: "2026-12-31",
  }, 201);
  const constraintPath = "/facilities/" + facility.id + "/optimizer-constraints";
  expect((await request.put(api + constraintPath, { headers, data: saved })).ok()).toBeTruthy();
  await send("/activities", { periodId: period.id, category: "ELECTRICITY", subCategory: "GRID",
    quantity: 400_000, unit: "kWh", activityDate: "2026-12-31" }, 201);
  const summaryPath = "/periods/" + period.id + "/summary";
  const initialSummary = await get(summaryPath);
  const initialSettings = await get(constraintPath);
  expect(initialSummary.totalCo2eKg).toBe(247_480);
  const planPath = "/periods/" + period.id + "/optimizer/plan";
  const body: PlanRequest = { ...planRequest, facilityId: facility.id };

  return {
    auth, facilityId: facility.id as string, periodId: period.id as string, body, send, get, planPath,
    async unchanged() {
      expect(await get(constraintPath)).toEqual(initialSettings);
      expect(await get(summaryPath)).toEqual(initialSummary);
    },
  };
}

function watchBrowser(page: Page) {
  const tracked = { planBodies: [] as PlanRequest[], explainedBodies: [] as PlanRequest[], forbidden: [] as string[] };
  page.on("request", (req) => {
    const url = new URL(req.url());
    if (scenario(req, "/optimizer/plan")) tracked.planBodies.push(req.postDataJSON() as PlanRequest);
    if (scenario(req, "/optimizer/plan/explanation")) tracked.explainedBodies.push(req.postDataJSON() as PlanRequest);
    if (req.method() === "PUT" || url.pathname === api + "/optimizer/options" || url.port === "18001"
      || /\/(?:macc|explain-plan)(?:\/|$)/.test(url.pathname)) tracked.forbidden.push(url.pathname);
  });
  return tracked;
}

async function ask(page: Page): Promise<ExplainedPlan> {
  const pending = page.waitForResponse((res) => scenario(res.request(), "/optimizer/plan/explanation"));
  await open(page).click();
  const res = await pending;
  expect(res.status()).toBe(200);
  expect(res.headers()["cache-control"]).toContain("no-store");
  return res.json();
}

test("D6 live template", async ({ page, request }) => {
  test.skip(process.env.D6_LIVE !== "1" || process.env.D6_GEMINI === "1", "Requires the isolated D6 stack in template mode");
  test.setTimeout(debug ? 0 : 180_000);
  const stack = await setupLive(request);
  const tracked = watchBrowser(page);
  await openSimulation(page, stack.auth, stack.facilityId, stack.periodId);
  expect(tracked.explainedBodies).toHaveLength(0);
  if (debug) await page.pause();
  const first = await ask(page);
  expect(tracked.explainedBodies).toEqual([tracked.planBodies.at(-1)]);
  expect(first.explanation).toEqual(sample.explanation);
  await expect(activeSource(page, "TEMPLATE")).toBeVisible();
  await expect(panel(page).getByText(/23,14 tấn/)).toBeVisible();
  await noOverflow(page);
  await panel(page).screenshot({ path: test.info().outputPath("d6-template-desktop.png") });
  await language(page, "en");
  await expect(panel(page).getByText(/23\.14 t CO₂e/)).toBeVisible();
  await language(page, "vi");
  await open(page, "Thu gọn").click();
  await open(page, "Xem lại giải thích").click();
  expect(tracked.explainedBodies).toHaveLength(1);

  for (const [millions, snippet] of [
    [50, "49.900.000 đồng"], [0, "Chưa chọn được giải pháp"], [100, "23,14 tấn"],
  ] as const) {
    await budget(page).fill(String(millions));
    await expect(simulation(page)).toHaveAttribute("data-budget", String(millions * 1_000_000));
    await expect(panel(page).locator("[data-source]")).toHaveCount(0);
    const response = await ask(page);
    expect(response.explanation.source).toBe("TEMPLATE");
    await expect(panel(page).getByText(new RegExp(snippet.replaceAll(".", "\\.")))).toBeVisible();
    if (millions === 0) {
      expect(response.explanation.layout).toBe("NOTICE");
      await panel(page).screenshot({ path: test.info().outputPath("d6-template-empty.png") });
    }
  }
  await page.setViewportSize({ width: 375, height: 812 });
  await noOverflow(page);
  await panel(page).screenshot({ path: test.info().outputPath("d6-template-mobile.png") });
  await page.getByLabel("Mái (m²)", { exact: true }).fill("0");
  await expect(open(page)).toBeVisible();
  const noRoof = await ask(page);
  expect(noRoof.plan.roofAreaM2).toBe(0);
  expect(noRoof.plan.items.map(({ code }) => code)).toEqual(["LED_LIGHTING", "VFD_MOTOR"]);
  expect(noRoof.plan.totals).toMatchObject({ annualReductionKg: 21_530.76, unspentVnd: 19_000_000 });
  expect(noRoof.explanation.textVi).not.toContain("lắp 2 kWp điện mặt trời áp mái");
  expect(tracked.explainedBodies).toHaveLength(5);

  const history: Record<string, number | string | boolean>[] = [];
  const cases = readFixture<BudgetCase[]>("d3/budgets.json");
  expect(cases).toHaveLength(14);
  const overview = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
  const integer = new Intl.NumberFormat("vi-VN");
  for (const fixture of cases) {
    const body = { ...stack.body, budgetVnd: fixture.budgetVnd };
    const plan: PlanResponse = await stack.send(stack.planPath, body);
    const explained: ExplainedPlan = await stack.send(stack.planPath + "/explanation", body);
    expect(explained.plan).toStrictEqual(plan);
    expect(plan.status).toBe("OPTIMAL");
    expect(plan.totals).toMatchObject({ investmentVnd: fixture.investmentVnd, annualSavingVnd: fixture.savingVnd });
    expect(Math.round(plan.totals!.annualReductionKg * 1_000_000)).toBe(fixture.reductionMicroKg);
    expect(Object.fromEntries(plan.items.map(({ code, lots }) => [code, lots]))).toEqual(Object.fromEntries([
      ["LED_LIGHTING", fixture.led], ["SOLAR_ROOFTOP", fixture.solarKwp], ["VFD_MOTOR", fixture.motors],
    ].filter(([, quantity]) => quantity !== 0)));
    expect(explained.explanation.source).toBe("TEMPLATE");
    if (plan.items.length) {
      const investment = fixture.investmentVnd % 1_000_000 === 0
        ? integer.format(fixture.investmentVnd / 1_000_000) + " triệu đồng"
        : integer.format(fixture.investmentVnd) + " đồng";
      expect(explained.explanation.textVi).toContain("Vốn đầu tư " + investment);
      expect(explained.explanation.textVi).toContain(overview.format(fixture.reductionMicroKg / 1_000_000_000) + " tấn CO₂e/năm");
    } else {
      expect(explained.explanation.layout).toBe("NOTICE");
      expect(explained.explanation.textVi).toContain("Chưa chọn được giải pháp");
    }
    history.push({
      budgetVnd: fixture.budgetVnd, investmentVnd: plan.totals!.investmentVnd,
      reductionMicroKg: fixture.reductionMicroKg, annualSavingVnd: plan.totals!.annualSavingVnd,
      source: explained.explanation.source, layout: explained.explanation.layout, samePlan: true,
    });
  }
  const min: PlanRequest = { ...stack.body, mode: "MIN_COST", budgetVnd: undefined };
  const savedTarget: ExplainedPlan = await stack.send(stack.planPath + "/explanation", min);
  expect(savedTarget.plan).toStrictEqual(await stack.send(stack.planPath, min));
  expect(savedTarget.plan).toMatchObject({ status: "OPTIMAL", targetMet: true, targetYear: 2030,
    totals: { investmentVnd: 119_000_000, annualReductionKg: 24_748 } });
  expect(savedTarget.explanation.textVi).toContain("24,75 tấn CO₂e/năm");
  expect(savedTarget.explanation.textVi).toContain("10% vào năm 2030");
  expect(savedTarget.explanation.textVi).not.toContain("Trần đầu tư");

  const impossible = { ...min, budgetVnd: 100_000_000 };
  const capped: ExplainedPlan = await stack.send(stack.planPath + "/explanation", impossible);
  expect(capped.plan).toStrictEqual(await stack.send(stack.planPath, impossible));
  expect(capped.plan).toMatchObject({ status: "INFEASIBLE", items: [] });
  expect(capped.plan).not.toHaveProperty("totals");
  expect(capped.plan).not.toHaveProperty("macc");
  expect(capped.explanation).toMatchObject({ source: "TEMPLATE", layout: "NOTICE", focus: "NONE" });
  expect(capped.explanation.textVi).toContain("trần đầu tư 100 triệu đồng");
  const explicit: ExplainedPlan = await stack.send(stack.planPath + "/explanation", { ...min, targetReductionPct: 10 });
  expect(explicit.plan.targetYear).toBeUndefined();
  expect(explicit.explanation.textVi).not.toContain("2030");

  const equipment: ExplainedPlan = await stack.send(stack.planPath + "/explanation", { ...stack.body, basis: "EQUIPMENT_ONLY" });
  expect(equipment.explanation.textVi).toContain("Kết quả chỉ xét thiết bị");
  expect(equipment.explanation.textVi).not.toContain("%");
  const halfYear = await stack.send("/periods", {
    facilityId: stack.facilityId, name: "Sáu tháng 2026", startDate: "2026-01-01", endDate: "2026-06-30",
  }, 201);
  const halfPath = "/periods/" + halfYear.id + "/optimizer/plan/explanation";
  expect(await stack.send(halfPath, stack.body, 422)).toMatchObject({ code: "INVALID_PERIOD_BASIS" });
  expect(await stack.send(halfPath, { ...stack.body, basis: "PROJECT_MONTHS" }, 422)).toMatchObject({ code: "BASELINE_UNAVAILABLE" });
  await stack.send("/activities", { periodId: halfYear.id, category: "ELECTRICITY", subCategory: "GRID",
    quantity: 200_000, unit: "kWh", activityDate: "2026-06-30" }, 201);
  const projection: ExplainedPlan = await stack.send(halfPath, { ...stack.body, basis: "PROJECT_MONTHS" });
  expect(projection.plan.baselineKg).toBe(247_480);
  expect(projection.explanation.textVi).toContain("quy đổi từ 6 tháng, chưa xét mùa vụ");
  expect(await stack.send(stack.planPath + "/explanation", { ...min, basis: "EQUIPMENT_ONLY" }, 422))
    .toMatchObject({ code: "TARGET_REQUIRES_BASELINE" });
  expect(await stack.send(stack.planPath + "/explanation", { ...stack.body, plan: sample.plan }, 400))
    .toMatchObject({ code: "VALIDATION_ERROR" });
  expect(tracked.forbidden).toEqual([]);
  await stack.unchanged();
  writeFileSync(test.info().outputPath("d6-live-budgets.json"), JSON.stringify(history, null, 2) + "\n");
});

test("D6 live Gemini", async ({ page, request }) => {
  test.skip(process.env.D6_LIVE !== "1" || process.env.D6_GEMINI !== "1", "Requires Gemini configured in the isolated D6 stack");
  test.setTimeout(debug ? 0 : 180_000);
  const stack = await setupLive(request);
  const tracked = watchBrowser(page);
  await openSimulation(page, stack.auth, stack.facilityId, stack.periodId);
  expect(tracked.explainedBodies).toHaveLength(0);
  if (debug) await page.pause();
  const result = await ask(page);
  expect(result.explanation.source).toBe("GEMINI");
  expect(tracked.explainedBodies).toEqual([tracked.planBodies.at(-1)]);
  expect(result.plan).toStrictEqual(await stack.send(stack.planPath, tracked.explainedBodies[0]));
  expect(result.plan.totals).toMatchObject({ investmentVnd: 100_000_000, annualReductionKg: 23_139.38 });
  expect(result.explanation.textVi).toContain("23,14 tấn CO₂e/năm");
  expect(result.explanation.textVi).toContain("−2.619.202");
  await expect(activeSource(page, "GEMINI")).toBeVisible();
  await noOverflow(page);
  await page.setViewportSize({ width: 375, height: 812 });
  await noOverflow(page);
  await panel(page).screenshot({ path: test.info().outputPath("d6-gemini.png") });
  expect(tracked.forbidden).toEqual([]);
  await stack.unchanged();
});
