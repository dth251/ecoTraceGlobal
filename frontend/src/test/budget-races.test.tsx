import { act, cleanup, renderHook } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@/api/client";
import { optimizerApi } from "@/api/optimizer";
import { readPlanMacc } from "@/pages/optimizer/planMacc";
import { useBudgetPlan } from "@/pages/optimizer/useBudgetPlan";
import { useAuthStore } from "@/stores/authStore";
import type { PlanRequest, PlanResponse } from "@/types/planner";

const body: PlanRequest = { facilityId: "f", mode: "MAX_REDUCTION", basis: "INVENTORY",
  budgetVnd: 100, ledCount: 1, motorCount: 0, motorKwEach: 0, oilBoilerTph: 0 };
function login(id: string) {
  useAuthStore.getState().setSession({
    accessToken: id, refreshToken: id, expiresIn: 900,
    user: { id, organizationId: id, role: "OWNER", organizationName: id, email: id + "@example.com", fullName: id },
  });
}
function response(req: PlanRequest, periodId = "p"): PlanResponse {
  return {
    periodId, facilityId: req.facilityId, basis: req.basis, mode: req.mode, budgetVnd: req.budgetVnd,
    status: "OPTIMAL", assumption: false, items: [], warnings: [],
    totals: { investmentVnd: 0, annualReductionKg: 0, annualSavingVnd: 0, roofUsedM2: 0 },
  };
}
function hold() {
  let finish!: (plan: PlanResponse) => void;
  let fail!: (reason: Error) => void;
  const promise = new Promise<PlanResponse>((resolve, reject) => { finish = resolve; fail = reject; });
  return { promise, finish, fail };
}
const clock = (ms: number) => act(async () => { await vi.advanceTimersByTimeAsync(ms); });

beforeEach(() => {
  login("one");
  vi.useFakeTimers();
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.restoreAllMocks();
  useAuthStore.getState().logout();
});

it("debounces 20 changes and does not rerun for equivalent input", async () => {
  const plan = vi.spyOn(optimizerApi, "plan").mockImplementation((_, req) => Promise.resolve(response(req)));
  const mounted = renderHook((req: PlanRequest) => useBudgetPlan("p", req), { initialProps: body });
  for (let i = 0; i < 20; i++) {
    await clock(20);
    mounted.rerender({ ...body, budgetVnd: 500 + i });
  }
  await clock(299);
  expect(plan).not.toHaveBeenCalled();
  await clock(1);
  expect(plan).toHaveBeenCalledTimes(1);
  expect(mounted.result.current.state).toMatchObject({ kind: "ready", data: { budgetVnd: 519 } });
  mounted.rerender({ ...body, budgetVnd: 519 });
  await clock(400);
  expect(plan).toHaveBeenCalledTimes(1);
});

it.each(["success", "error"])("ignores stale %s and its MACC through a change back to the starting budget", async (kind) => {
  const a = hold(), b = hold(), c = hold();
  const plan = vi.spyOn(optimizerApi, "plan").mockReturnValueOnce(a.promise).mockReturnValueOnce(b.promise).mockReturnValueOnce(c.promise);
  const start = { ...body, budgetVnd: 300_000 };
  const mounted = renderHook((req: PlanRequest) => {
    const { state } = useBudgetPlan("p", req);
    return { state, macc: state.kind === "ready" ? readPlanMacc(state.data) : null };
  }, { initialProps: start });
  const emptyMacc = { status: "READY", bars: [], totalReductionTonnes: 0 } satisfies PlanResponse["macc"];
  const selected: PlanResponse = {
    ...response(start),
    assumption: true,
    items: [{
      code: "LED_LIGHTING", nameVi: "Đèn LED", nameEn: "LED lights", lots: 1, units: 1, unit: "bộ đèn",
      investmentVnd: 300_000, annualSavingVnd: 197_964, annualReductionKg: 66.8196, roofUsedM2: 0,
      assumption: true, assumptions: "Giả định V15", source: "Danh mục V15",
    }],
    totals: { investmentVnd: 300_000, annualSavingVnd: 197_964, annualReductionKg: 66.8196, roofUsedM2: 0 },
    macc: {
      status: "READY", totalReductionTonnes: 0.0668196, bars: [{
        code: "LED_LIGHTING", lifetimeYears: 10, annualReductionTonnes: 0.0668196, startTonnes: 0, endTonnes: 0.0668196,
        costPerTonneCo2eVnd: -2_513_694, simplePaybackYears: 1.52,
      }],
    },
  };
  await clock(300);
  const other = { ...start, budgetVnd: 0 };
  mounted.rerender(other);
  expect(plan.mock.calls[0][2]?.aborted).toBe(true);
  await clock(300);
  await act(async () => b.finish({ ...response(other), macc: emptyMacc }));
  expect(mounted.result.current).toMatchObject({
    state: { kind: "ready", data: { budgetVnd: 0 } }, macc: { kind: "empty" },
  });
  const returnToStart = { ...start, ledCount: 0 };
  mounted.rerender(returnToStart);
  await clock(300);
  await act(async () => {
    if (kind === "success") a.finish(selected);
    else a.fail(new ApiError(0, "NETWORK_ERROR", ""));
  });
  expect(mounted.result.current).toMatchObject({ state: { kind: "pending" }, macc: null });
  await act(async () => c.finish({ ...response(returnToStart), macc: emptyMacc }));
  expect(mounted.result.current).toMatchObject({
    state: { kind: "ready", data: { budgetVnd: 300_000, assumption: false } }, macc: { kind: "empty" },
  });
  expect(plan.mock.calls[2][1].ledCount).toBe(0);
});

it("cancels on invalid input, period or session changes and unmount", async () => {
  const first = hold(), next = hold();
  const plan = vi.spyOn(optimizerApi, "plan").mockReturnValueOnce(first.promise).mockReturnValue(next.promise);
  const initial = { p: "p", req: body as PlanRequest | null };
  const mounted = renderHook(({ p, req }) => useBudgetPlan(p, req), { initialProps: initial });
  await clock(300);
  mounted.rerender({ ...initial, req: null });
  expect(plan.mock.calls[0][2]?.aborted).toBe(true);
  expect(mounted.result.current.state.kind).toBe("idle");
  mounted.rerender({ p: "other", req: { ...body, facilityId: "second" } });
  await clock(300);
  act(() => login("two"));
  expect(plan.mock.calls[1][2]?.aborted).toBe(true);
  await act(async () => first.finish(response(body)));
  expect(mounted.result.current.state.kind).toBe("pending");
  await clock(300);
  act(() => useAuthStore.getState().logout());
  expect(plan.mock.calls[2][2]?.aborted).toBe(true);
  expect(mounted.result.current.state.kind).toBe("idle");
  act(() => login("three"));
  await clock(300);
  mounted.unmount();
  expect(plan.mock.calls[3][2]?.aborted).toBe(true);
});

it("shows current timeout, permits retry and rejects a mismatched response", async () => {
  const stuck = hold();
  const plan = vi.spyOn(optimizerApi, "plan").mockReturnValueOnce(stuck.promise)
    .mockRejectedValueOnce(new ApiError(503, "PLANNER_UNAVAILABLE", ""))
    .mockResolvedValueOnce(response(body, "wrong")).mockResolvedValueOnce(response(body));
  const mounted = renderHook(() => useBudgetPlan("p", body));
  await clock(6300);
  expect(plan.mock.calls[0][2]?.aborted).toBe(true);
  expect(mounted.result.current.state).toMatchObject({ kind: "error", error: { code: "PLANNER_TIMEOUT" } });
  act(() => mounted.result.current.retry());
  await clock(0);
  expect(mounted.result.current.state).toMatchObject({ error: { code: "PLANNER_UNAVAILABLE" } });
  act(() => mounted.result.current.retry());
  await clock(0);
  expect(mounted.result.current.state).toMatchObject({ error: { code: "INVALID_PLANNER_RESPONSE" } });
  act(() => mounted.result.current.retry());
  await clock(0);
  expect(mounted.result.current.state.kind).toBe("ready");
});
