import { expect, test } from "@playwright/test";

test("redirects unauthenticated user from documents to login", async ({ page }) => {
  await page.goto("/documents");
  await expect(page).toHaveURL(/\/login/);
});

test("shows a mixed AI draft and moves focus to the next field on a phone viewport", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.addInitScript(() => {
    localStorage.setItem("lang", "en");
    localStorage.setItem("ecotrace-auth", JSON.stringify({
      version: 0, state: {
        accessToken: "entry-fixture", refreshToken: "entry-fixture", expiresIn: 900, sessionVersion: 1,
        user: { id: "user", role: "OWNER", organizationId: "org", organizationName: "EcoTrace", fullName: "Tester" },
      },
    }));
  });
  await page.route("**/api/v1/**", (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path.endsWith("/documents/draft/file")) return route.fulfill({ status: 404, json: {} });
    if (path.endsWith("/documents/draft/entry")) {
      return route.fulfill({ json: {
        documentId: "draft", docType: "ELECTRICITY_BILL", fileName: "draft.pdf", status: "EXTRACTED", aiDraft: true,
        data: { supplierName: "Test", totalKwh: 100 }, issues: [],
        fieldStatus: { totalKwh: { status: "AUTO_APPROVED", pError: 0.0072, reasons: [], aiFields: ["quantity"] } },
      } });
    }
    return route.fulfill({ json: [] });
  });
  await page.goto("/documents/draft/entry");
  const number = page.getByLabel(/kWh/i);
  await expect(number).toHaveAccessibleDescription("AI approved");
  await page.getByRole("button", { name: "Next field to review" }).press("Enter");
  await expect(page.locator('[data-entry-review="review"] input').first()).toBeFocused();
  await number.fill("101");
  await expect(number).toHaveAccessibleDescription("Edited");
});
