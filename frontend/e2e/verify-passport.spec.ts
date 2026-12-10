import { expect, test } from "@playwright/test";

const hash = "9894993e0f2673f98800107a5d32df95a9583b0b3ce64640a56bc8e5a66fd90a";
const merkle = {algorithm: "ET-MERKLE-SHA256-V1", root:"1adc116053e62d57f0394f3013cd0c8bf5357b654fa3842fe038027d2e6aacf9", leafCount:1, scope:"REPORTING_PERIOD"};
const verification = {status:"VALID", signatureValid:true, companyName:"Merkle Demo", productName:"Test product", periodName:"2026",
  directPerUnit:1, indirectPerUnit:2, precursorPerUnit:0, totalPerUnit:3, actualDataShare:1, verificationLevel:"SELF_DECLARED", revokedAt:null, hash:"00".repeat(32), merkle};

test.beforeEach(async ({page}) => {
  await page.addInitScript(() => localStorage.setItem("lang", "en"));
});

test("checks original and changed file using local hashing (mocked API)", async ({page}) => {
  await page.route("**/api/v1/public/verify/*", route => route.fulfill({json:verification}));
  await page.route("**/api/v1/public/verify/*/proof?*", route => {
    expect(route.request().method()).toBe("GET"); expect(route.request().postData()).toBeNull();
    return new URL(route.request().url()).searchParams.get("sha256") === hash
      ? route.fulfill({json:{...merkle,fileSha256:hash,leafIndex:0,path:[],status:"VALID",signatureValid:true}})
      : route.fulfill({status:404,json:{code:"DOCUMENT_NOT_IN_PASSPORT",message:"Absent"}});
  });
  await page.goto("/verify/ET-MERKLE");
  const input = page.getByLabel("Choose original file");
  await input.setInputFiles({name:"original.pdf",mimeType:"application/pdf",buffer:Buffer.from("invoice-A")});
  await expect(page.getByRole("status")).toContainText("belongs to the document set");
  await page.screenshot({path:test.info().outputPath("membership-match.png"),fullPage:true});
  await input.setInputFiles({name:"edited.pdf",mimeType:"application/pdf",buffer:Buffer.from("invoice-A-edited")});
  await expect(page.getByRole("status")).toContainText("not in this passport");
});

test("legacy and revoked passports remain distinct (mocked API)", async ({page}) => {
  await page.route("**/api/v1/public/verify/*", route => route.fulfill({json:{...verification,merkle:null}}));
  await page.goto("/verify/ET-LEGACY");
  await expect(page.getByText("Document verification is not available for this passport.")).toBeVisible();
  await expect(page.getByLabel("Choose original file")).toHaveCount(0);
});

test("revocation after page load removes valid badge (mocked API)", async ({page}) => {
  await page.route("**/api/v1/public/verify/*", route => route.fulfill({json:verification}));
  await page.route("**/api/v1/public/verify/*/proof?*", route => route.fulfill({json:{...merkle,fileSha256:hash,leafIndex:0,path:[],status:"REVOKED",signatureValid:true}}));
  await page.goto("/verify/ET-REVOKED");
  await page.getByLabel("Choose original file").setInputFiles({name:"original.pdf",mimeType:"application/pdf",buffer:Buffer.from("invoice-A")});
  await expect(page.getByRole("status")).toContainText("has been revoked");
  await expect(page.locator("h1").locator("..").getByText(/valid/i)).toHaveCount(0);
});

test("revoked nonmember response updates header and preserves absence result", async ({page}) => {
  await page.route("**/api/v1/public/verify/*", route => route.fulfill({json:verification}));
  await page.route("**/api/v1/public/verify/*/proof?*", route => route.fulfill({status:404,json:{code:"DOCUMENT_NOT_IN_PASSPORT",details:{status:"REVOKED",signatureValid:true}}}));
  await page.goto("/verify/ET-REVOKED-NONMEMBER");
  await page.getByLabel("Choose original file").setInputFiles({name:"edited.txt",mimeType:"text/plain",buffer:Buffer.from("invoice-A-edited")});
  await expect(page.getByRole("status")).toContainText("not in this passport");
  await expect(page.locator("h1").locator("..").getByText("Revoked",{exact:true})).toBeVisible();
});

test("public passport verification route is accessible without login", async ({ page }) => {
  await page.goto("/verify/ET-7KQ2-9XMA");
  await expect(page).toHaveURL(/\/verify\/ET-7KQ2-9XMA/);
});

if (process.env.LIVE_MERKLE_CODE) {
  test("original and edited files against live backend snapshot", async ({page}) => {
    await page.goto(`/verify/${process.env.LIVE_MERKLE_CODE}`);
    const file = page.getByLabel("Choose original file");
    await file.setInputFiles({name:"original-invoice-A.txt",mimeType:"text/plain",buffer:Buffer.from("invoice-A")});
    await expect(page.getByRole("status")).toContainText("belongs to the document set");
    await page.screenshot({path:test.info().outputPath("live-membership.png"),fullPage:true});
    await file.setInputFiles({name:"modified-invoice-A.txt",mimeType:"text/plain",buffer:Buffer.from("invoice-A-edited")});
    await expect(page.getByRole("status")).toContainText("not in this passport");
  });
}
