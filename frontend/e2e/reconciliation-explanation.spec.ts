import { readFileSync } from "node:fs";
import { expect, test, type Page } from "@playwright/test";
import type { CheckResult, ExplainedReport, ReconciliationReport } from "../src/types/domain";
import { seedB7 } from "./fixtures/b7";

const fixture = JSON.parse(
  readFileSync(new URL("../src/test/fixtures/b7-ambiguous.json", import.meta.url), "utf8"),
) as ExplainedReport;
const periodId = fixture.report.periodId;
const facilityId = "00000000-0000-4000-8000-000000000098";
const original = {
  ...fixture.report,
  checkedAt: "2026-12-16T03:00:00Z",
  checks: [
    {
      ...fixture.report.checks[0],
      message: "Chờ đối chiếu vận đơn",
      messageEn: "Shipments awaiting review",
    },
  ],
};

for (const variant of [
  { name: "desktop", width: 1366, height: 768 },
  { name: "narrow", width: 375, height: 812 },
]) {
  test(`B7 mock ${variant.name} retries and opens evidence links from the latest report`, async ({
    page,
  }, info) => {
    await page.setViewportSize({ width: variant.width, height: variant.height });
    await page.addInitScript(
      ({ selectedPeriod, selectedFacility }) => {
        localStorage.setItem(
          "ecotrace-auth",
          JSON.stringify({
            state: {
              accessToken: "browser-fixture",
              refreshToken: "browser-fixture",
              sessionVersion: 1,
              user: {
                id: "reviewer",
                organizationId: "example",
                fullName: "B7 Reviewer",
                role: "VIEWER",
                emailVerified: true,
              },
            },
            version: 0,
          }),
        );
        localStorage.setItem(
          "ecotrace-context",
          JSON.stringify({
            state: { periodId: selectedPeriod, facilityId: selectedFacility },
            version: 0,
          }),
        );
        if (!localStorage.getItem("lang")) localStorage.setItem("lang", "vi");
      },
      { selectedPeriod: periodId, selectedFacility: facilityId },
    );

    let posts = 0;
    await page.route("**/api/v1/**", async (route) => {
      const request = route.request();
      const url = new URL(request.url());
      switch (url.pathname.replace(/^\/api\/v1/, "")) {
        case "/reconciliation":
          return route.fulfill({ json: original });
        case "/reconciliation/explain":
          expect(request.method()).toBe("POST");
          expect(url.searchParams.get("periodId")).toBe(periodId);
          expect(request.postData()).toBeNull();
          posts++;
          return posts === 1
            ? route.fulfill({ status: 503, json: { code: "UNAVAILABLE" } })
            : route.fulfill({ json: fixture });
        case "/reconciliation/norms":
          return route.fulfill({ json: { industry: "TEXTILE", norms: {}, thresholds: {} } });
        case "/facilities":
          return route.fulfill({ json: [{ id: facilityId, name: "Xưởng sợi B7" }] });
        case "/periods":
          return route.fulfill({
            json: [
              {
                id: periodId,
                facilityId,
                name: "B7 tháng 03/2026",
                startDate: "2026-03-01",
                endDate: "2026-03-31",
                status: "OPEN",
              },
            ],
          });
        case `/periods/${periodId}/summary`:
          return route.fulfill({
            json: {
              periodId,
              totalCo2eKg: 0,
              scope1Co2eKg: 0,
              scope2Co2eKg: 0,
              scope3Co2eKg: 0,
              byMonth: [],
              topSources: [],
            },
          });
        default:
          return route.fulfill({ json: [] });
      }
    });

    await page.goto("/dashboard", { waitUntil: "domcontentloaded" });
    const card = page.getByRole("region", { name: "Kiểm tra hồ sơ" });
    await expect(card.getByText(/Chờ đối chiếu vận đơn/)).toBeVisible();
    expect(posts).toBe(0);
    const button = card.getByRole("button", { name: "Kiểm tra lại và giải thích" });
    await button.click();
    await expect(card.getByRole("alert")).toHaveText("Chưa lấy được giải thích mới. Hãy thử lại.");
    await expect(card.getByText(/Chờ đối chiếu vận đơn/)).toBeVisible();
    await button.click();
    const summary = card.locator("summary").filter({ hasText: "Có 1/1 vận đơn cần kiểm tra" });
    await expect(summary).toBeVisible();
    await expect(card.locator("time")).toHaveAttribute("datetime", fixture.report.checkedAt);
    await summary.focus();
    await page.keyboard.press("Enter");
    const details = card.getByRole("region", { name: "Giải thích" });
    await expect(details.getByText("Giải thích theo mẫu")).toBeVisible();
    await page.keyboard.press("Tab");
    const shipment = details.getByRole("link", { name: "VD-07.png" });
    await expect(shipment).toBeFocused();
    for (const evidence of fixture.explanations[0].items[0].documents) {
      await expect(details.getByRole("link", { name: evidence.fileName!, exact: true })).toHaveAttribute(
        "href",
        `/documents?documentId=${evidence.id}`,
      );
    }
    await expect(card.getByText(/Chờ đối chiếu vận đơn/)).toHaveCount(0);
    expect(await card.evaluate((el) => el.scrollWidth <= el.clientWidth)).toBe(true);
    await page.screenshot({ path: info.outputPath(`b7-mock-${variant.name}.png`), fullPage: true });
    await page.getByRole("group", { name: "Language" }).getByRole("button", { name: "EN" }).click();
    await expect(page.getByText("Template explanation")).toBeVisible();
    await expect(page.getByText(/Compare the shipper/)).toBeVisible();
    expect(posts).toBe(2);
  });
}

const checks = ["MASS_BALANCE", "ENERGY_INTENSITY", "SHIPMENT_MATCH", "PERIOD_CONTINUITY"];
const b7Path = "/api/v1/reconciliation/explain";
const findCheck = (report: ReconciliationReport, code: string) => {
  const check = report.checks.find((c) => c.code === code);
  expect(check, code).toBeDefined();
  return check as CheckResult;
};

async function recheck(page: Page) {
  const pending = page.waitForResponse((r) => r.url().includes(b7Path) && r.request().method() === "POST");
  await page.getByRole("button", { name: "Kiểm tra lại và giải thích" }).click();
  const response = await pending;
  expect(response.ok()).toBe(true);
  return response.json() as Promise<ExplainedReport>;
}

const sizes = [
  { name: "desktop", width: 1366, height: 768 },
  { name: "narrow", width: 375, height: 812 },
];

for (const { name, width, height } of sizes) {
  test(`B7 live ${name} explains and opens the right source file`, async ({ page, request }, info) => {
    test.skip(process.env.B7_LIVE !== "1", "Use an isolated live B7 stack");
    const demo = name === "desktop" && process.env.B7_DEMO === "1" && !process.env.CI;
    test.setTimeout(demo ? 0 : 120_000);
    await page.setViewportSize({ width, height });
    const seed = await seedB7(request);
    const baseline = await seed.reconciliation<ReconciliationReport>();
    for (const code of checks) expect(findCheck(baseline, code).status).toBe("SKIPPED");
    if (process.env.B7_BASELINE !== "1") {
      await seed.openDashboard(page);
      const empty = await recheck(page);
      expect(empty.explanations).toHaveLength(4);
      expect(empty.explanations.every((e) => e.status === "SKIPPED" && e.items[0].documents.length === 0)).toBe(true);
    }

    const { shipmentId, invoices, enterShipper } = await seed.populate(page);
    const expected = [shipmentId, ...invoices].sort();
    const original = await seed.reconciliation<ReconciliationReport>();
    expect(findCheck(original, "SHIPMENT_MATCH")).toMatchObject({
      status: "WARNING", expected: 1, actual: 0,
      details: { unmatchedDetails: [{ reason: "AMBIGUOUS", candidateCount: 2, shipmentDocumentId: shipmentId }] },
    });
    for (const code of ["MASS_BALANCE", "ENERGY_INTENSITY"]) expect(findCheck(original, code).status).toBe("SKIPPED");
    expect(findCheck(original, "PERIOD_CONTINUITY")).toMatchObject({ status: "FAILED" });
    expect(findCheck(original, "SHIPMENT_MATCH").documentIds.toSorted()).toEqual(expected);
    if (process.env.B7_BASELINE === "1") return;

    let posts = 0;
    page.on("request", (r) => { if (r.url().includes(b7Path) && r.method() === "POST") posts++; });
    await page.reload();
    const warning = await recheck(page);
    const { checkedAt: originalTime, ...originalReport } = original;
    const { checkedAt: warningTime, ...warningReport } = warning.report;
    expect(originalTime && warningTime).toBeTruthy();
    expect(warningReport).toEqual(originalReport);
    const group = warning.explanations.find((e) => e.code === "SHIPMENT_MATCH");
    expect(group).toMatchObject({ status: "WARNING", totalCases: 1, items: [{ reason: "AMBIGUOUS", source: "TEMPLATE" }] });
    expect(group!.items[0].documents.map((d) => d.id).sort()).toEqual(expected);

    const row = page.locator("details").filter({ hasText: "Có 1/1 vận đơn cần kiểm tra." });
    await row.locator("summary").focus();
    await page.keyboard.press("Enter");
    await expect(row.getByText("Có nhiều hóa đơn cùng xếp hạng cao nhất", { exact: false })).toBeVisible();
    await expect(row.getByText("Đối chiếu bên gửi trên vận đơn với bên bán trên từng hóa đơn.")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    await page.screenshot({ path: info.outputPath("warning.png"), fullPage: true });
    await page.getByRole("button", { name: /^en$/i }).click();
    await expect(page.locator("details").getByText("Several invoices share the highest rank", { exact: false })).toBeVisible();
    expect(posts).toBe(1);
    await page.getByRole("button", { name: /^vi$/i }).click();

    const fileNames = ["VD-07.png", "HD-01.png", "HD-02.png"];
    for (const [index, file] of fileNames.entries()) {
      await row.getByRole("link", { name: file, exact: true }).click();
      await expect(page).toHaveURL(new RegExp(`/documents\\?documentId=${[shipmentId, ...invoices][index]}$`));
      const preview = page.getByRole("img", { name: file });
      await expect(preview).toBeVisible();
      await expect.poll(() => preview.evaluate((img) => (img as HTMLImageElement).naturalWidth)).toBeGreaterThan(0);
      await page.screenshot({ path: info.outputPath(file), fullPage: true });
      await page.goto("/dashboard");
      await recheck(page);
      await row.locator("summary").click();
    }
    if (demo) {
      await page.pause();
      await page.goto("/dashboard");
    }

    await enterShipper();
    const matched = await recheck(page);
    expect(matched.report.status).toBe("FAILED");
    expect(findCheck(matched.report, "SHIPMENT_MATCH")).toMatchObject({
      status: "PASSED",
      details: { pairs: [{ reason: "CONTEXT_MATCH", daysApart: 1, weightDeviationPct: 0 }] },
    });
    const match = matched.explanations.find((e) => e.code === "SHIPMENT_MATCH");
    expect(match).toMatchObject({ status: "PASSED", totalCases: 1, items: [{ reason: "CONTEXT_MATCH", source: "TEMPLATE" }] });
    expect(match!.items[0].documents.map((d) => [d.id, d.role])).toEqual([
      [shipmentId, "SHIPMENT"], [invoices[0], "MATCHED"],
    ]);
    const passed = page.locator("details").filter({ hasText: "Tất cả 1 vận đơn đều khớp" });
    if ((await passed.getAttribute("open")) === null) await passed.locator("summary").click();
    await expect(passed.getByRole("link", { name: "HD-01.png" })).toBeVisible();
    await expect(passed.getByRole("link", { name: "HD-02.png" })).toHaveCount(0);
    if (demo) await page.pause();
  });
}
