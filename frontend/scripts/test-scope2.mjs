// Run after npm run build. Generate only invented data. The inputs never leave the test browser.
import assert from "node:assert/strict";
import { mkdir, writeFile, readFile } from "node:fs/promises";
import { cpus, totalmem, platform } from "node:os";
import { chromium } from "@playwright/test";
import { PDFDocument, StandardFonts } from "pdf-lib";
import { preview } from "vite";

const dir = "scope2-samples";
await mkdir(dir, { recursive: true });
const server = process.env.ECO_OFFLINE_URL ? null : await preview({ preview: { host: "127.0.0.1", port: 4387, strictPort: true } });
const url = process.env.ECO_OFFLINE_URL || "http://127.0.0.1:4387/offline.html";
const browser = await chromium.launch({ channel: process.env.CHROME_CHANNEL || undefined });
const page = await browser.newPage({ acceptDownloads: true });
page.on("pageerror", e => console.error(e.message));
page.on("console", v => { if (v.type() === "error") console.error(v.text()); });
const samples = [];
async function generate(id, quantity, unit, split) {
  const expected = { startDate: "2026-07-01", endDate: "2026-07-31", quantity, unit };
  const energy = "Dien nang tieu thu: " + String(quantity).replace(".", ",") + " " + unit;
  const lines = ["HOA DON DIEN", "Cong ty: PRIVATE987", "MST: 0123456789", "Chi so cong to: 88888 kWh",
    ...split === "train" ? ["Tu ngay: 01/07/2026", "Den ngay: 31/07/2026", energy]
      : [energy, "Ky dien: 01/07/2026 - 31/07/2026"], "Tong tien: 909090 VND"];
  async function sample(kind, bytes) {
    const name = id + "-" + kind;
    await writeFile(dir + "/" + name, bytes);
    samples.push({ id, name, layout: id, split, expected });
  }
  await sample("source.xml", "<Electricity><Customer>PRIVATE987</Customer><MST>0123456789</MST><Meter>88888</Meter>" +
    "<StartDate>2026-07-01</StartDate><EndDate>2026-07-31</EndDate><Quantity>" + quantity +
    "</Quantity><Unit>" + unit + "</Unit><TotalAmount>909090</TotalAmount></Electricity>");
  const pdf = await PDFDocument.create();
  const font = await pdf.embedFont(StandardFonts.Helvetica);
  pdf.setTitle("PRIVATE987");
  const paper = pdf.addPage([600, 480]);
  lines.forEach((line, i) => paper.drawText(line, { x: 34, y: 428 - 48 * i, size: 20, font }));
  await sample("text.pdf", await pdf.save());
  for (const kind of ["scan", "skew", "blur", "glare", "compressed"]) {
    const data = await page.evaluate(({ lines, kind }) => {
      const c = document.createElement("canvas");
      c.width = 1200; c.height = 940;
      const ctx = c.getContext("2d");
      ctx.fillStyle = "white"; ctx.fillRect(0, 0, 1200, 940);
      ctx.fillStyle = "black"; ctx.font = "42px Arial";
      if (kind === "skew") ctx.rotate(0.03);
      if (kind === "blur") ctx.filter = "blur(1.5px)";
      lines.forEach((line, i) => ctx.fillText(line, 65, 95 + i * 95));
      if (kind === "glare") {
        const gradient = ctx.createRadialGradient(460, 500, 0, 460, 500, 300);
        gradient.addColorStop(0, "#ffffffca"); gradient.addColorStop(1, "#ffffff00");
        ctx.fillStyle = gradient; ctx.fillRect(0, 0, 1200, 940);
      }
      return c.toDataURL("image/jpeg", kind === "compressed" ? 0.15 : 0.94).split(",")[1];
    }, { lines, kind });
    const jpg = Buffer.from(data, "base64");
    if (kind === "scan") {
      const scan = await PDFDocument.create();
      const image = await scan.embedJpg(jpg);
      scan.addPage([600, 470]).drawImage(image, { x: 0, y: 0, width: 600, height: 470 });
      await sample("scan.pdf", await scan.save());
    } else await sample(kind + ".jpg", jpg);
  }
}
try {
  await generate("A", 1000, "kWh", "train");
  await generate("B", 1.25, "MWh", "holdout");
  await writeFile(dir + "/manifest.json", JSON.stringify({ source: "EcoTrace synthetic, test use", samples }, null, 2));
  const requests = [];
  page.on("request", req => requests.push(req.url()));
  await page.goto(url);
  const chooser = page.locator('input[type=file]');
  await chooser.waitFor({ timeout: 45000 });
  assert(requests.every(u => u.startsWith(new URL(url).origin + "/") || u.startsWith("blob:")));
  requests.length = 0;
  await page.context().setOffline(true);
  const results = [];
  const download = async (binary = false) => {
    const promise = page.waitForEvent("download");
    await page.getByText("Tải bản đã duyệt").click();
    const result = await promise;
    assert.match(result.suggestedFilename(), /^ecotrace-approved\.(json|xml|pdf|png)$/);
    return readFile(await result.path(), binary ? null : "utf8");
  };
  for (const { name, expected } of samples) {
    const before = performance.now();
    await chooser.setInputFiles(dir + "/" + name);
    await page.locator("canvas").waitFor({ timeout: 30000 });
    const ms = Math.round(performance.now() - before);
    const inputs = page.locator('input[type=date],input[type=text],select[aria-label="Đơn vị"]');
    const values = await inputs.evaluateAll(nodes => nodes.map(el => el.value));
    const mistakes = Object.values(expected).flatMap((v, i) => String(v) !== values[i] ? [i] : []);
    const reference = expected.unit === "kWh" ? 659.2 : 824;
    const rawKwh = values[2] && values[3] ? Number(values[2]) * (values[3] === "MWh" ? 1000 : 1) : null;
    results.push({ name, ms, values, mistakes, rawKwh, reference, deltaKg: rawKwh === null ? null : +(rawKwh * 0.6592 - reference).toFixed(6) });
    console.log(name, ms, values);
    if (name.endsWith("source.xml") || name.endsWith("text.pdf")) assert.deepEqual(mistakes, []);
    for (const i of mistakes) {
      const text = String(Object.values(expected)[i]);
      if (i === 3) await inputs.nth(i).selectOption(text);
      else await inputs.nth(i).fill(text);
    }
    assert((await page.getByTestId("offline-result").innerText()).includes(String(reference)));
    assert(await page.getByText("Tải bản đã duyệt").isDisabled());
    if (name.endsWith(".xml")) {
      await page.getByLabel("Doanh nghiệp").uncheck();
      await page.getByLabel("Doanh nghiệp").check();
      const box = await page.locator("canvas").boundingBox();
      await page.mouse.move(box.x + 20, box.y + 20);
      await page.mouse.down(); await page.mouse.move(box.x + 96, box.y + 45); await page.mouse.up();
      await page.getByText("Hoàn tác vùng vẽ (1)").click();
    }
    await page.getByText("Tôi đã kiểm tra").click();
    assert.deepEqual(JSON.parse(await download()), expected);
    await page.getByLabel("Định dạng").selectOption("xml");
    assert(await page.getByText("Tải bản đã duyệt").isDisabled());
    await page.getByText("Tôi đã kiểm tra").click();
    const xml = await download();
    assert.equal(xml, "<Electricity>\n" + Object.entries(expected).map(([k,v]) => "  <" + k + ">" + v + "</" + k + ">").join("\n") + "\n</Electricity>");
    for (const type of ["png", "pdf"]) {
      await page.getByLabel("Định dạng").selectOption(type);
      await page.getByText("Tôi đã kiểm tra").click();
      const bytes = await download(true);
      assert(!bytes.includes("PRIVATE987") && !bytes.includes("909090 VND"));
      if (type === "png") assert.equal(bytes.subarray(1, 4).toString(), "PNG");
      else {
        const clean = await PDFDocument.load(bytes);
        assert.equal(clean.getPageCount(), 1);
        assert.equal(clean.getTitle(), undefined);
        assert.equal(clean.getPage(0).node.Annots()?.size() ?? 0, 0);
      }
    }
    await page.getByText("Hủy và xóa bản xem").click();
    await chooser.waitFor();
    assert.equal(await page.locator("canvas").count(), 0);
  }
  let downloads = 0;
  page.on("download", () => downloads++);
  await chooser.setInputFiles(dir + "/A-source.xml");
  await page.getByText("Hủy và xóa bản xem").click();
  await chooser.waitFor();
  assert.equal(downloads, 0);
  assert.deepEqual(requests.filter(u => !u.startsWith("blob:")), []);
  const times = results.map(r => r.ms).sort((a,b) => a-b);
  const summary = { cpu: cpus()[0].model, ramGiB: Math.round(totalmem()/2**30), platform: platform(), browser: browser.version(),
    median: (times[6]+times[7])/2, p95: times[13], correct: results.filter(r => r.mistakes.length === 0).length,
    correctFields: 56 - results.reduce((n,r) => n+r.mistakes.length, 0), requests: requests.length };
  console.log(summary);
  await writeFile(dir + "/results.json", JSON.stringify({ summary, results }, null, 2));
} finally {
  await browser.close();
  if (server) server.httpServer.close();
}
