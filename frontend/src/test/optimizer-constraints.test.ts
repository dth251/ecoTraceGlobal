import { afterEach, expect, it, vi } from "vitest";
import { buildConstraintRequest, type ConstraintDraft } from "@/lib/optimizerConstraints";
import { optimizerApi } from "@/api/optimizer";
const draft: ConstraintDraft = {
  roofAreaM2: "",
  budgetVnd: "",
  targetReductionPct: "",
  targetYear: "",
  note: "",
};
afterEach(() => vi.unstubAllGlobals());
it("distinguishes missing constraints from zero", () => {
  expect(buildConstraintRequest(draft).budgetVnd).toBeNull();
  expect(buildConstraintRequest({ ...draft, budgetVnd: "0" }).budgetVnd).toBe("0");
});
it("keeps large decimal values through a GET", async () => {
  vi.stubGlobal(
    "fetch",
    vi
      .fn()
      .mockResolvedValue(
        new Response(
          '{"facilityId":"f","roofAreaM2":0,"budgetVnd":9007199254740993.25,"targetReductionPct":20.25,"targetYear":2030,"note":null}',
        ),
      ),
  );
  const r = await optimizerApi.constraints("f");
  expect(r.budgetVnd).toBe("9007199254740993.25");
  expect(r.targetYear).toBe(2030);
  expect(r.roofAreaM2).toBe("0");
});
it.each([
  { targetReductionPct: "20" },
  { targetYear: "2030" },
  { roofAreaM2: "-1" },
  { budgetVnd: "-1" },
  { targetReductionPct: "0", targetYear: "2030" },
  { targetReductionPct: "100.01", targetYear: "2030" },
  { targetReductionPct: "100.0000000000000000001", targetYear: "2030" },
  { targetReductionPct: "20", targetYear: "2024" },
  { targetReductionPct: "20", targetYear: "2101" },
  { note: "a".repeat(1001) },
  { budgetVnd: "1e10" },
])("rejects invalid constraints %o", (invalid) => {
  expect(() => buildConstraintRequest({ ...draft, ...invalid })).toThrow();
});
it.each([2025, 2100])("accepts inclusive year %s and 100 percent", (year) => {
  expect(
    buildConstraintRequest({ ...draft, targetReductionPct: "100", targetYear: String(year) }),
  ).toMatchObject({ targetReductionPct: "100", targetYear: year });
});
it.each(["0.001", "10000000000000000"])(
  "rejects budget precision the database cannot preserve: %s",
  (budgetVnd) => {
    expect(() => buildConstraintRequest({ ...draft, budgetVnd })).toThrow();
  },
);
