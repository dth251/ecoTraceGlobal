import { describe, expect, it } from "vitest";
import { budgetScales, budgetText, fullMonths, parseBudget, parseEquipment, parseReductionTarget, rangeBudget, scaleFor } from "@/pages/optimizer/budgetInput";

describe("budget input", () => {
  it.each([["10,25", 10.25], ["100", 100], ["0", null], ["100.01", null], ["1.234", null]])(
    "validates target %s", (value, expected) => expect(parseReductionTarget(value)).toBe(expected),
  );
  it.each([
    ["0", 0], ["0,000001", 1], ["0.299999", 299999], ["99,999999", 99999999],
    ["100", 100000000], ["100,5", 100500000], ["100.5", 100500000],
    ["10000000", 10000000000000], [" 100.000001 ", 100000001],
    ["", null], ["100.", null], ["1.000.000", null], ["1e3", null], ["-1", null],
    ["0.0000001", null], ["10000000.000001", null],
  ])("parses %s exactly", (text, expected) => expect(parseBudget(text)).toBe(expected));

  it("keeps exact input and snaps only for the slider", () => {
    expect(budgetText(99999999, "vi")).toBe("99,999999");
    expect(budgetText(99999999, "en")).toBe("99.999999");
    expect(scaleFor(200000001)).toBe(1);
    expect(budgetScales[scaleFor(10000000000000)]).toBe(10000000000000);
    expect(rangeBudget(99999999, 200000000)).toBe(100000000);
    expect(rangeBudget(99999999, 200000000, "ArrowLeft")).toBe(99900000);
    expect(rangeBudget(99999999, 200000000, "ArrowRight")).toBe(100000000);
    expect(rangeBudget(35, 200000000, "Home")).toBe(0);
    expect(rangeBudget(35, 200000000, "End")).toBe(200000000);
  });

  it("checks field precision and full periods without timezone ambiguity", () => {
    expect(parseEquipment("5,5", 10000, 1)).toBe(5.5);
    expect(parseEquipment("5,55", 10000, 1)).toBeNull();
    expect(parseEquipment("1000001", 1000000, 0)).toBeNull();
    expect(fullMonths("2024-02-01", "2024-02-29")).toBe(1);
    expect(fullMonths("2026-10-01", "2027-09-30")).toBe(12);
    expect(fullMonths("2026-10-01", "2027-01-31")).toBe(4);
    expect(fullMonths("2026-10-02", "2026-12-31")).toBeNull();
  });
});
