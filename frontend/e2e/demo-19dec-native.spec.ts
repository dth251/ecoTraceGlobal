import type {
  AuthResponse,
  Facility,
  Period,
  Product,
  DocumentItem,
  Passport,
  MerkleProof,
} from "../src/types/domain";
import { test, expect, type APIResponse, type APIRequestContext } from "@playwright/test";
import { createHash, randomBytes } from "node:crypto";

// Opt in: requires the isolated backend/PostgreSQL, MOCK_MODE AI and localhost Mailpit.
test.skip(process.env.E2E_NATIVE_DEMO !== "1", "Requires the isolated demo services");
const image = Buffer.from(
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=",
  "base64",
);
async function body<T = Record<string, unknown>>(response: APIResponse): Promise<T> {
  expect(response.ok(), await response.text()).toBeTruthy();
  return (await response.json()) as T;
}
async function emailLink(request: APIRequestContext, email: string, kind: string) {
  let link = "";
  await expect
    .poll(
      async () => {
        const inbox = (await (await request.get("http://localhost:18025/api/v1/messages")).json()) as {
          messages: { ID: string; To: { Address: string }[] }[];
        };
        for (const item of inbox.messages ?? []) {
          if (!(item.To ?? []).some((to: { Address: string }) => to.Address === email)) continue;
          const detail = (await (
            await request.get(`http://localhost:18025/api/v1/message/${item.ID}`)
          ).json()) as { Text: string };
          const match = (detail.Text as string).match(new RegExp(`https?://[^\\s]+/${kind}#token=[^\\s]+`));
          if (match) {
            link = match[0];
            return true;
          }
        }
        return false;
      },
      { timeout: 15000 },
    )
    .toBeTruthy();
  return link;
}
for (const viewport of [
  { width: 1366, height: 900 },
  { width: 390, height: 844 },
]) {
  test(`B8 D2 K4 K6 with real backend at ${viewport.width}px`, async ({ page, request }) => {
    test.setTimeout(120000);
    await page.setViewportSize(viewport);
    const email = `native-${Date.now()}-${viewport.width}@example.test`;
    // Each disposable account gets fresh credentials; the suffix guarantees the password policy.
    const password = `${randomBytes(24).toString("base64url")}aA1!`;
    const resetPassword = `${randomBytes(24).toString("base64url")}aA1!`;
    const session = await body<AuthResponse>(
      await request.post("/api/v1/auth/register", {
        data: { organizationName: "Native demo textile", fullName: "Demo Owner", email, password },
      }),
    );
    const headers = { Authorization: `Bearer ${session.accessToken}` };
    const facility = await body<Facility>(
      await request.post("/api/v1/facilities", {
        headers,
        data: { name: "Demo factory", country: "VN", gridRegion: "VN" },
      }),
    );
    const period = await body<Period>(
      await request.post("/api/v1/periods", {
        headers,
        data: {
          facilityId: facility.id,
          name: "January 2026",
          startDate: "2026-01-01",
          endDate: "2026-01-31",
        },
      }),
    );
    const product = await body<Product>(
      await request.post("/api/v1/products", { headers, data: { name: "Demo yarn", unit: "t" } }),
    );
    const document = await body<DocumentItem>(
      await request.post("/api/v1/documents", {
        headers,
        multipart: {
          periodId: period.id,
          docType: "ELECTRICITY_BILL",
          file: { name: "demo-invoice.png", mimeType: "image/png", buffer: image },
        },
      }),
    );
    await body(
      await request.put(`/api/v1/documents/${document.id}/entry`, {
        headers,
        data: {
          data: { startDate: "2026-01-01", endDate: "2026-01-31", totalKwh: 100 },
          acknowledgeWarnings: true,
        },
      }),
    );
    await body(
      await request.post(`/api/v1/periods/${period.id}/production`, {
        headers,
        data: [{ productId: product.id, quantity: 1, unit: "t" }],
      }),
    );
    await body(await request.post(`/api/v1/periods/${period.id}/calculate`, { headers }));
    await body(await request.post(`/api/v1/periods/${period.id}/lock`, { headers }));
    const readiness = await body<{ can_issue: boolean }>(
      await request.get(`/api/v1/periods/${period.id}/passports/readiness?productId=${product.id}`, {
        headers,
      }),
    );
    expect(readiness.can_issue, JSON.stringify(readiness)).toBe(true);
    const root = await body<Passport>(
      await request.post(`/api/v1/periods/${period.id}/passports`, {
        headers,
        data: { productId: product.id },
      }),
    );
    await page.goto("/login");
    await page.evaluate(
      ({ session, facility, period }) => {
        localStorage.setItem("lang", "en");
        localStorage.setItem(
          "ecotrace-auth",
          JSON.stringify({ state: { ...session, sessionVersion: 1 }, version: 0 }),
        );
        localStorage.setItem(
          "ecotrace-context",
          JSON.stringify({ state: { facilityId: facility.id, periodId: period.id }, version: 0 }),
        );
      },
      { session, facility, period },
    );
    await page.goto("/dashboard");
    await expect(page.getByRole("heading", { name: "Profile checks" })).toBeVisible();
    await expect(page.getByText(/Some checks could not run/)).toBeVisible();
    await page.goto(`/documents?documentId=${document.id}`);
    await expect(page.getByRole("region", { name: "View document" })).toBeVisible();
    await page.goto("/optimizer");
    await page.getByLabel("Roof area (m²)").fill("0");
    await page.getByLabel("Budget (VND)").fill("2000000.25");
    await page.getByRole("button", { name: "Save constraints" }).click();
    await expect(page.getByText(/Saved for this facility/)).toBeVisible();
    await page.reload();
    await expect(page.getByLabel("Budget (VND)")).toHaveValue("2000000.25");
    await expect(page.getByLabel("Roof area (m²)")).toHaveValue(/^0(?:\.0+)?$/);
    const historicalPage=await page.context().newPage();
    await historicalPage.goto(`/verify/${root.publicCode}`);
    await expect(historicalPage.getByText("Signature valid",{exact:true})).toBeVisible();
    await page.bringToFront();
    await page.goto("/passports");
    await page
      .getByRole("button", { name: /QR & Details/ })
      .first()
      .click();
    await page.getByRole("button", { name: "Issue replacement" }).click();
    await page.getByLabel("Reason").fill("Demo replacement");
    await page.getByRole("button", { name: "Confirm", exact: true }).click();
    await expect(page.getByText("Version 2", { exact: true })).toBeVisible();
    const versions = await body<Passport[]>(
      await request.get(`/api/v1/periods/${period.id}/passports`, { headers }),
    );
    const second = versions.find((p) => p.versionNumber === 2);
    expect(second).toBeTruthy();
    if (!second) throw new Error("Replacement missing");
    await historicalPage.bringToFront();
    await historicalPage.getByLabel("Choose original file",{exact:true}).setInputFiles({name:"absent.txt",mimeType:"text/plain",buffer:Buffer.from("not part of this passport")});
    await expect(historicalPage.getByText("Superseded",{exact:true})).toBeVisible();
    await historicalPage.getByLabel("Choose original file",{exact:true}).setInputFiles({name:"demo-invoice.png",mimeType:"image/png",buffer:image});
    await expect(historicalPage.getByText("The file belongs to this historical passport. A newer version exists.")).toBeVisible();
    await historicalPage.close();
    await page.bringToFront();
    await page.goto(`/verify/${root.publicCode}`);
    await expect(page.getByText("Superseded", { exact: true })).toBeVisible();
    await expect(page.getByRole("link", { name: "View latest version" })).toHaveAttribute(
      "href",
      `/verify/${second.publicCode}`,
    );
    await page
      .getByLabel("Choose original file", { exact: true })
      .setInputFiles({ name: "demo-invoice.png", mimeType: "image/png", buffer: image });
    await expect(
      page.getByText("The file belongs to this historical passport. A newer version exists."),
    ).toBeVisible();
    expect(
      (
        await body<MerkleProof>(
          await request.get(
            `/api/v1/public/verify/${root.publicCode}/proof?sha256=${createHash("sha256").update(image).digest("hex")}`,
          ),
        )
      ).status,
    ).toBe("SUPERSEDED");
    await request.post(`/api/v1/passports/${second.id}/revoke`, {
      headers,
      data: { reason: "Demo revocation" },
    });
    await page.goto(`/verify/${second.publicCode}`);
    await expect(page.getByText("Revoked", { exact: true })).toBeVisible();
    await page.screenshot({
      path: `../.superpowers/sdd/2026-12-13-b8-d2-k4-k6-implementation/verify-${viewport.width}.png`,
      fullPage: true,
      animations: "disabled",
    });
    const verifyLink = await emailLink(request, email, "verify-email");
    await page.goto("/dashboard");
    await expect(page.getByRole("button",{name:"Resend verification email"})).toBeVisible();
    const verificationTab=await page.context().newPage();
    await verificationTab.goto(verifyLink);
    await expect(verificationTab).not.toHaveURL(/token=/);
    await verificationTab.getByRole("button", { name: "Verify email", exact: true }).click();
    await expect(verificationTab.getByText("Email verified.", { exact: true })).toBeVisible();
    await verificationTab.close();
    await page.bringToFront();
    await expect(page.getByRole("button",{name:"Resend verification email"})).not.toBeVisible();
    await page.goto("/forgot-password");
    await page.getByLabel("Email", { exact: true }).fill(email);
    await page.getByRole("button", { name: "Send reset link" }).click();
    await expect
      .poll(async () => (await request.post("/api/v1/auth/forgot-password", { data: { email } })).status(), {
        timeout: 70000,
        intervals: [5000],
      })
      .toBe(202);
    const resetLink = await emailLink(request, email, "reset-password");
    await page.goto(resetLink);
    await expect(page).not.toHaveURL(/token=/);
    await page.getByLabel("New password", { exact: true }).fill(resetPassword);
    await page.getByLabel("Repeat password", { exact: true }).fill(resetPassword);
    await page.getByRole("button", { name: "Reset password", exact: true }).click();
    await expect(page.getByText("Password updated. Please log in again.", { exact: true })).toBeVisible();
    expect((await request.get("/api/v1/auth/email-verification", { headers })).status()).toBe(401);
    expect(
      (await request.post("/api/v1/auth/refresh", { data: { refreshToken: session.refreshToken } })).status(),
    ).toBe(401);
    expect(
      (await request.post("/api/v1/auth/login", { data: { email, password: resetPassword } })).ok(),
    ).toBeTruthy();
  });
}
