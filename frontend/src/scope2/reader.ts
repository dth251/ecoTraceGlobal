import { createWorker, OEM, PSM, type Worker } from "tesseract.js";
import { getDocument, GlobalWorkerOptions, PDFWorker } from "pdfjs-dist";
import workerUrl from "pdfjs-dist/build/pdf.worker.min.mjs?url";
import { fields, readLines, xmlLines, type Line } from "./invoice";

export interface PageView {
  method: "XML" | "PDF" | "OCR";
  canvas: HTMLCanvasElement;
  lines: Line[];
  uncertain?: string[];
}
export interface Reading extends ReturnType<typeof readLines> {
  pages: PageView[];
  locations: { page: number; line: Line }[];
}

function sheet(width: number, height: number) {
  const canvas = document.createElement("canvas");
  canvas.width = Math.ceil(width);
  canvas.height = Math.ceil(height);
  const ctx = canvas.getContext("2d", { willReadFrequently: true })!;
  ctx.fillStyle = "white";
  ctx.fillRect(0, 0, width, height);
  return ctx;
}

function xmlView(source: string): PageView {
  const rows = xmlLines(source);
  const ctx = sheet(1200, Math.max(240, 90 + rows.length * 44));
  ctx.font = "26px sans-serif";
  ctx.fillStyle = "#142e36";
  const lines = rows.map((text, i) => {
    const y = i * 44 + 24;
    ctx.fillText(text, 24, y + 29, 1150);
    return { text, box: { x: 20, y, w: 1160, h: 38 } };
  });
  return { method: "XML", canvas: ctx.canvas, lines };
}

async function ocr(canvas: HTMLCanvasElement, worker: Worker): Promise<PageView> {
  const { data } = await worker.recognize(canvas, {}, { blocks: true, text: true });
  const lines = (data.blocks ?? []).flatMap(b => b.paragraphs.flatMap(p => p.lines.map(line => {
    const { x0, y0, x1, y1 } = line.bbox;
    return { text: line.text.trim(), box: { x: x0, y: y0, w: x1 - x0, h: y1 - y0 } };
  })));
  // Glare can erase a leading digit or decimal point. Re-read a high-contrast
  // image and require manual input on disagreement, never pick the larger value.
  const ctx = sheet(canvas.width, canvas.height);
  ctx.drawImage(canvas, 0, 0);
  const pixels = ctx.getImageData(0, 0, canvas.width, canvas.height);
  for (let i = 0; i < pixels.data.length; i += 4) {
    const value = pixels.data[i] * 0.299 + pixels.data[i + 1] * 0.587 + pixels.data[i + 2] * 0.114;
    pixels.data[i] = pixels.data[i + 1] = pixels.data[i + 2] = value > 218 ? 255 : 0;
  }
  ctx.putImageData(pixels, 0, 0);
  const second = await worker.recognize(ctx.canvas);
  const check = readLines(second.data.text.split(/\r?\n/)).draft;
  const first = readLines(lines.map(l => l.text)).draft;
  const uncertain = fields.filter(key => first[key] && first[key] !== check[key]);
  return { method: "OCR", canvas, lines, uncertain };
}

async function pdfPages(file: File, pdf: PDFWorker, worker: Worker) {
  const task = getDocument({
    data: new Uint8Array(await file.arrayBuffer()), worker: pdf,
    isEvalSupported: false, useSystemFonts: true, maxImageSize: 20_000_000,
  });
  task.onPassword = () => { void task.destroy(); };
  const pages: PageView[] = [];
  try {
    const doc = await task.promise;
    if (doc.numPages > 5) throw Error("pages");
    for (let pageNum = 1; pageNum <= doc.numPages; pageNum++) {
      const page = await doc.getPage(pageNum);
      const size = page.getViewport({ scale: 1 });
      const viewport = page.getViewport({ scale: 2100 / Math.max(size.width, size.height) });
      const ctx = sheet(viewport.width, viewport.height);
      await page.render({ canvasContext: ctx, viewport }).promise;
      const lines: Line[] = [];
      const content = await page.getTextContent();
      for (const item of content.items) {
        if (!("str" in item) || !item.str.trim()) continue;
        const [x, y] = viewport.convertToViewportPoint(item.transform[4], item.transform[5]);
        const h = item.height * viewport.scale;
        const w = item.width * viewport.scale;
        const prior = lines.at(-1);
        if (prior && Math.abs(prior.box.y + prior.box.h - y) < h * 0.45 && x >= prior.box.x) {
          prior.text += " " + item.str;
          prior.box.w = Math.max(prior.box.w, x + w - prior.box.x);
        } else lines.push({ text: item.str, box: { x, y: y - h, w, h } });
      }
      const found = readLines(lines.map(l => l.text));
      pages.push(found.draft.quantity && found.draft.startDate && found.draft.endDate
        ? { method: "PDF", canvas: ctx.canvas, lines } : await ocr(ctx.canvas, worker));
    }
    return pages;
  } finally {
    await task.destroy();
  }
}

export async function localReader() {
  GlobalWorkerOptions.workerSrc = workerUrl;
  const pdf = new PDFWorker();
  const root = new URL("/local-ocr/", location.origin).href;
  let worker: Worker;
  try {
    await pdf.promise;
    worker = await createWorker("vie+eng", OEM.LSTM_ONLY, {
      workerPath: root + "worker.min.js", corePath: root + "core.js", langPath: root,
      workerBlobURL: false, cacheMethod: "none",
    });
    await worker.setParameters({ tessedit_pageseg_mode: PSM.SINGLE_BLOCK });
  } catch (error) {
    pdf.destroy();
    throw error;
  }
  return {
    close() { pdf.destroy(); void worker.terminate(); },
    async read(file: File): Promise<Reading> {
      if (file.size > 15 * 1024 * 1024 || !file.size) throw Error("size");
      let pages: PageView[];
      if (/\.xml$/i.test(file.name)) pages = [xmlView(await file.text())];
      else if (/\.pdf$/i.test(file.name)) pages = await pdfPages(file, pdf, worker);
      else if (/\.(jpe?g|png|webp)$/i.test(file.name)) {
        const image = await createImageBitmap(file);
        const scale = Math.min(2, 2200 / Math.max(image.width, image.height));
        const ctx = sheet(image.width * scale, image.height * scale);
        ctx.drawImage(image, 0, 0, ctx.canvas.width, ctx.canvas.height);
        image.close();
        pages = [await ocr(ctx.canvas, worker)];
      } else throw Error("format");
      const locations = pages.flatMap((p, page) => p.lines.map(line => ({ page, line })));
      const result = readLines(locations.map(p => p.line.text), pages[0].method === "XML");
      for (const key of fields) {
        if (pages.some(p => p.uncertain?.includes(key))) result.draft[key] = "";
      }
      return { pages, locations, ...result };
    },
  };
}
