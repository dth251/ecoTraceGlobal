import { expect, it } from "vitest";
import { fields, privacyGroup, readLines, shareText, validated, xmlLines } from "@/scope2/invoice";

const bill = { startDate: "2026-07-01", endDate: "2026-07-31", quantity: 1.125, unit: "MWh" as const };

it("round trips only approved fields and ignores extra input properties", () => {
  const source = { ...bill, customer: "PRIVATE", filename: "id", bandQuantities: [1.125] };
  const xml = shareText(source, fields, "xml");
  expect(xml).not.toMatch(/PRIVATE|filename|bandQuantities/);
  expect(validated(readLines(xmlLines(xml), true).draft)).toEqual(bill);
  expect(JSON.parse(shareText(source, ["quantity"], "json"))).toEqual({ quantity: 1.125 });
});

it("keeps meter readings out and asks for review when different values compete", () => {
  const lines = ["Chỉ số công tơ: 9800 kWh", "Kỳ điện: 1/7/2026 - 31/7/2026", "Điện năng tiêu thụ: 1.250,5 kWh"];
  expect(readLines(lines).draft).toEqual({ ...bill, quantity: "1250.5", unit: "kWh" });
  expect(readLines([...lines, "Tổng điện: 1250 kWh"]).draft.quantity).toBe("");
  expect(readLines(["Chỉ số điện năng: 998 kWh"]).draft.quantity).toBe("");
  expect(readLines(["Điện năng: -12 kWh"]).draft.quantity).toBe("");
  expect(readLines(["Điện năng: 1, 25 MWh"]).draft.quantity).toBe("");
});

it("reads namespaced quantity and unit but rejects entity declarations", () => {
  const xml = '<root xmlns:a="urn:a"><a:HHDVu><THHDVu>Tiền điện</THHDVu><SLuong>1234.5</SLuong><DVTinh>kWh</DVTinh></a:HHDVu></root>';
  expect(readLines(xmlLines(xml), true).draft.quantity).toBe("1234.5");
  expect(() => xmlLines('<!DOCTYPE r [<!ENTITY x "test">]><r>&x;</r>')).toThrow();
  expect(() => xmlLines("<broken>")).toThrow();
});

it("blocks invalid dates, unsupported units and invalid amounts", () => {
  for (const change of [{ endDate: "2026-06-01" }, { endDate: "2026-02-30" },
    { quantity: "0" }, { quantity: "-1" }, { unit: "Wh" }, { quantity: "1e8" }]) {
    expect(validated({ ...bill, quantity: "1.25", ...change })).toBeNull();
  }
});

it("recognises sensitive labels without accents", () => {
  expect(["Tên doanh nghiệp", "Ma so thue", "Số tiền thanh toán", "Địa chỉ"].map(privacyGroup))
    .toEqual(["identity", "tax", "amount", "other"]);
});
