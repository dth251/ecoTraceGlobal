import { z } from "zod";
import type { ApprovedElectricity } from "@/api/emissions";

export const approvedFile = z.strictObject({
  startDate: z.string().date(),
  endDate: z.string().date(),
  quantity: z.number().positive().lt(1e12).refine(n => Number(n.toFixed(6)) === n),
  unit: z.enum(["kWh", "MWh"]),
  bandQuantities: z.array(z.number().nonnegative().lt(1e12).refine(n => Number(n.toFixed(6)) === n)).optional(),
}).refine(v => v.endDate >= v.startDate);

export type Bill = Pick<ApprovedElectricity, "startDate" | "endDate" | "quantity" | "unit">;
export const fields = ["startDate", "endDate", "quantity", "unit"] as const;
export type Field = typeof fields[number];
export type Draft = Record<Field, string>;
export const emptyDraft: Draft = { startDate: "", endDate: "", quantity: "", unit: "" };
export type Box = { x: number; y: number; w: number; h: number };
export type Line = { text: string; box: Box };
export type Category = "identity" | "tax" | "amount" | "other";

function fold(text: string) {
  return text.normalize("NFD").replace(/[\u0300-\u036f]/g, "").replace(/đ/gi, "d").toLowerCase().trim();
}

export function privacyGroup(text: string): Category | undefined {
  const s = fold(text);
  if (/ma so thue|tax.?id|\bmst\b/.test(s)) return "tax";
  if (/thanh tien|tong tien|tien dien|amount|thanh toan|\bvnd\b|don gia/.test(s)) return "amount";
  if (/doanh nghiep|cong ty|khach hang|customer|company|nguoi mua|nguoi ban|nha cung cap/.test(s)) return "identity";
  if (/dia chi|address|cong to|meter|tai khoan|dien thoai|email|@|ma gd|ma tra cuu|so hoa don/.test(s)) return "other";
}

function dateIso(raw: string) {
  const parts = raw.split(/[-/.]/);
  if (parts[0].length !== 4) parts.reverse();
  const iso = parts.map(v => v.padStart(2, "0")).join("-");
  return z.string().date().safeParse(iso).success ? iso : "";
}

// Vietnamese printed invoices use dots for groups. XML decimal values use a dot.
function amount(raw: string, xml: boolean) {
  const s = raw.trim().replace(/\s+/g, "");
  if (!xml && /^\d{1,3}(?:\.\d{3})+(?:,\d+)?$/.test(s)) return s.replaceAll(".", "").replace(",", ".");
  return /^\d+(?:[.,]\d+)?$/.test(s) ? s.replace(",", ".") : "";
}

export function readLines(lines: string[], xml = false) {
  const choices = Object.fromEntries(fields.map(k => [k, new Map<string, number>()])) as Record<Field, Map<string, number>>;
  function set(field: Field, value: string, index: number) {
    if (value) choices[field].set(value, index);
  }
  lines.forEach((original, index) => {
    const text = fold(original);
    const dates = text.match(/\b(?:\d{4}[-/.]\d{1,2}[-/.]\d{1,2}|\d{1,2}[-/.]\d{1,2}[-/.]\d{4})\b/g) ?? [];
    if (dates.length === 2 && /ky|period|tu ngay|^tu |from/.test(text)) {
      set("startDate", dateIso(dates[0]), index);
      set("endDate", dateIso(dates[1]), index);
    } else if (dates.length === 1) {
      if (/tu ngay|start date|bat dau|^from/.test(text)) set("startDate", dateIso(dates[0]), index);
      if (/den ngay|end date|ket thuc|^to /.test(text)) set("endDate", dateIso(dates[0]), index);
    }
    if (/chi so|meter|don gia|unit price|thanh tien|vnd/.test(text)) return;
    if (/[-−]\s*\d|[.,]\s+\d|\d\s+\d/.test(text)) return;
    if (!/dien nang|san luong|tieu thu|consumption|energy used|tong dien|total energy/.test(text)) return;
    const matches = [...text.matchAll(/(?:^|[\s:=])(\d+(?:[.,]\d+)*)\s*([km])\s*w\s*h\b/g)];
    for (const m of matches) {
      set("quantity", amount(m[1], xml), index);
      set("unit", m[2] === "m" ? "MWh" : "kWh", index);
    }
  });
  const draft = { ...emptyDraft };
  const positions: Partial<Record<Field, number>> = {};
  for (const field of fields) {
    if (choices[field].size !== 1) continue;
    const [value, index] = [...choices[field]][0];
    draft[field] = value;
    positions[field] = index;
  }
  return { draft, positions };
}

export function xmlLines(source: string) {
  if (/<!DOCTYPE|<!ENTITY/i.test(source) || source.length > 2_000_000) throw Error("XML");
  const doc = new DOMParser().parseFromString(source, "application/xml");
  if (doc.querySelector("parsererror")) throw Error("XML");
  const elements = Array.from(doc.getElementsByTagName("*"));
  const lines: string[] = [];
  const labels: Record<string, string> = {
    startdate: "Từ ngày", tungay: "Từ ngày", enddate: "Đến ngày", denngay: "Đến ngày",
    ten: "Doanh nghiệp", customer: "Khách hàng", company: "Doanh nghiệp", mst: "MST",
    taxid: "MST", totalamount: "Thành tiền", tgtttbso: "Thành tiền", dchi: "Địa chỉ",
    meter: "Công tơ", customerid: "Mã khách hàng", period: "Kỳ điện",
  };
  for (const node of elements) {
    if (node.childElementCount) continue;
    const key = node.localName.toLowerCase();
    const value = node.textContent?.trim() ?? "";
    if (!value) continue;
    const sibling = (pattern: RegExp) => Array.from(node.parentElement?.children ?? [])
      .find(el => pattern.test(el.localName))?.textContent?.trim();
    if (/^(quantity|consumption|diennang|sanluong|sluong|invoicedquantity)$/.test(key)) {
      const item = sibling(/^(THHDVu|ItemName|Description)$/i);
      if (item && !/dien|electric/.test(fold(item))) continue;
      const unit = node.getAttribute("unitCode") ?? sibling(/^(unit|DVTinh)$/i);
      if (unit && /^(kwh|mwh)$/i.test(unit) && /^\d+(?:[.,]\d+)?$/.test(value)) {
        lines.push("Điện năng: " + value + " " + unit);
      }
    } else if (labels[key]) lines.push(labels[key] + ": " + value.slice(0, 90));
    if (lines.length > 100) throw Error("XML");
  }
  return lines;
}

export function validated(draft: Draft): Bill | null {
  if (!/^\d+([.,]\d{1,6})?$/.test(draft.quantity)) return null;
  const parsed = approvedFile.safeParse({
    startDate: draft.startDate, endDate: draft.endDate,
    quantity: Number(draft.quantity.replace(",", ".")), unit: draft.unit,
  });
  return parsed.success ? parsed.data : null;
}

// Reconstruct only typed data. Never copy PDF objects, pixels, XML attributes or the original filename.
export function shareText(bill: Bill, selected: readonly Field[], format: "json" | "xml") {
  const { startDate, endDate, quantity, unit } = bill;
  const approved = approvedFile.parse({ startDate, endDate, quantity, unit });
  const pairs = fields.filter(k => selected.includes(k)).map(k => [k, approved[k]]);
  if (format === "json") return JSON.stringify(Object.fromEntries(pairs), null, 2);
  return "<Electricity>\n" + pairs.map(([k, v]) => "  <" + k + ">" + v + "</" + k + ">").join("\n") + "\n</Electricity>";
}
