import { randomUUID } from "node:crypto";
import { expect, type APIRequestContext, type Page } from "@playwright/test";
import type { AuthResponse, DocType } from "../../src/types/domain";

const api = "/api/v1";
const shipment = {
  bolNumber: "VD-07",
  mode: "ROAD",
  origin: "Đồng Nai",
  destination: "Bình Dương",
  weightKg: 1250,
  distanceKm: 80,
  date: "2026-03-15",
  shipperName: "",
  cargoGroup: "COTTON",
};

async function image(page: Page, name: string, fields: string[]) {
  const url = await page.evaluate(({ name, fields }) => {
    const canvas = document.createElement("canvas");
    canvas.width = 900;
    canvas.height = 560;
    const ctx = canvas.getContext("2d")!;
    ctx.fillStyle = "white";
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.fillStyle = "black";
    ctx.font = "28px sans-serif";
    ["DỮ LIỆU THỬ", name, ...fields].forEach((line, index) => ctx.fillText(line, 48, 60 + index * 48));
    return canvas.toDataURL("image/png");
  }, { name, fields });
  return Buffer.from(url.split(",")[1], "base64");
}

export async function seedB7(request: APIRequestContext) {
  const registration = await request.post(api + "/auth/register", {
    data: {
      organizationName: "B7 Test " + randomUUID(),
      fullName: "Hoang B7 Test",
      email: `b7-${randomUUID()}@example.test`,
      password: "B7a!" + randomUUID(),
    },
  });
  expect(registration.status(), "Register B7 test organization").toBe(201);
  const auth: AuthResponse = await registration.json();
  const headers = { Authorization: "Bearer " + auth.accessToken };
  async function jsonRequest<T>(method: "GET" | "POST" | "PUT", path: string, data?: object): Promise<T> {
    const response = await request.fetch(api + path, { method, headers, ...(data ? { data } : {}) });
    expect(response.ok(), `${method} ${path} returned ${response.status()}`).toBeTruthy();
    return response.json();
  }
  await jsonRequest("PUT", "/organizations/me/industry-profile", { industry: "TEXTILE", norms: [] });
  const facility = await jsonRequest<{ id: string }>("POST", "/facilities", {
    name: "Xưởng sợi B7", country: "VN", gridRegion: "VN",
  });
  const period = await jsonRequest<{ id: string }>("POST", "/periods", {
    facilityId: facility.id,
    name: "B7 tháng 03/2026",
    startDate: "2026-03-01",
    endDate: "2026-03-31",
  });
  async function saveEntry(id: string, type: DocType, data: object) {
    await jsonRequest("PUT", `/documents/${id}/entry`, { docType: type, data, acknowledgeWarnings: true });
  }
  async function upload(page: Page, name: string, type: DocType, data: object, lines: string[]) {
    const response = await request.post(api + "/documents", { headers, multipart: {
      periodId: period.id,
      docType: type,
      file: { name, mimeType: "image/png", buffer: await image(page, name, lines) },
    } });
    expect(response.status(), "Upload " + name).toBe(201);
    const { id } = await response.json() as { id: string };
    await saveEntry(id, type, data);
    return id;
  }
  async function populate(page: Page) {
    const material = { materialGroup: "COTTON", quantityKg: 1250, date: "2026-03-14" };
    const invoices = [];
    for (const [name, supplier] of [["HD-01.png", "CTY TNHH AN PHÚ"], ["HD-02.png", "Minh Long"]]) {
      invoices.push(await upload(page, name, "MATERIAL_INVOICE", { ...material, supplier },
        [supplier, "Bông · 1250 kg", "2026-03-14"]));
    }
    const shipmentId = await upload(page, "VD-07.png", "BILL_OF_LADING", shipment,
      ["Công ty TNHH An Phú", "Bông · 1250 kg · 80 km", "2026-03-15"]);
    await upload(page, "EVN-03.png", "ELECTRICITY_BILL", {
      supplierName: "Điện lực thử", startDate: "2026-03-01", endDate: "2026-03-31", totalKwh: 1200,
    }, ["Điện lực thử", "1200 kWh", "2026-03-01 → 2026-03-31"]);
    const documents = await jsonRequest<{ status: string }[]>("GET", `/documents?periodId=${period.id}`);
    expect(documents.map((d) => d.status)).toEqual(Array(4).fill("ENTERED"));
    return {
      shipmentId,
      invoices,
      async enterShipper() {
        await saveEntry(shipmentId, "BILL_OF_LADING", { ...shipment, shipperName: "Công ty TNHH An Phú" });
      },
    };
  }
  async function openDashboard(page: Page) {
    await page.addInitScript(({ auth, facilityId, periodId }) => {
      if (!localStorage.getItem("ecotrace-auth")) {
        localStorage.setItem("ecotrace-auth", JSON.stringify({ state: { ...auth, sessionVersion: 1 }, version: 0 }));
        localStorage.setItem("ecotrace-context", JSON.stringify({ state: { facilityId, periodId }, version: 0 }));
      }
      if (!localStorage.getItem("lang")) localStorage.setItem("lang", "vi");
    }, { auth, facilityId: facility.id, periodId: period.id });
    await page.goto("/dashboard");
  }
  return { populate, openDashboard, reconciliation: <T>() =>
    jsonRequest<T>("GET", `/reconciliation?periodId=${period.id}`) };
}
