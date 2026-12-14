import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { StrictMode } from "react";
import { act, cleanup, renderHook } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@/api/client";
import { optimizerApi } from "@/api/optimizer";
import { useBudgetPlan } from "@/pages/optimizer/useBudgetPlan";
import { usePlanExplanation } from "@/pages/optimizer/usePlanExplanation";
import { useAuthStore } from "@/stores/authStore";
import type { ExplainedPlan, PlanRequest } from "@/types/planner";

const fixture = (file: string) => JSON.parse(readFileSync(resolve(process.cwd(), "../ai-service/tests/fixtures/d6", file), "utf8"));
const example = fixture("explained-100m.json") as ExplainedPlan;
const request = fixture("plan-request.json") as PlanRequest;
const period = example.plan.periodId;
const props = { req: request, plan: example.plan };

function login(id: string) {
  useAuthStore.getState().setSession({
    accessToken: "fixture", refreshToken: "fixture", expiresIn: 1,
    user: { id, organizationId: "org", organizationName: "Fixture", fullName: "Owner", email: "owner@example.test", role: "OWNER" },
  });
}

function hold() {
  let finish!: (payload: ExplainedPlan) => void;
  let fail!: (error: unknown) => void;
  const promise = new Promise<ExplainedPlan>((resolve, reject) => { finish = resolve; fail = reject; });
  return { promise, finish, fail };
}

const clock = (time: number) => act(async () => { await vi.advanceTimersByTimeAsync(time); });

function mount() {
  return renderHook(({ req, plan }) => usePlanExplanation(period, req, plan),
    { initialProps: props, wrapper: StrictMode });
}

beforeEach(() => {
  login("owner");
  vi.useFakeTimers();
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.restoreAllMocks();
  useAuthStore.getState().logout();
});

it("never loads D6 after D3 debounce or equivalent rerenders, and suppresses simultaneous clicks", async () => {
  vi.spyOn(optimizerApi, "plan").mockResolvedValue(example.plan);
  const wait = hold();
  const fetcher = vi.spyOn(optimizerApi, "explainPlan").mockReturnValue(wait.promise);
  const budget = renderHook((req) => useBudgetPlan(period, req), { initialProps: request, wrapper: StrictMode });
  const panel = mount();
  await clock(300);
  expect(budget.result.current.state.kind).toBe("ready");
  panel.rerender({ ...props, req: { ...request } });
  expect(fetcher).not.toHaveBeenCalled();
  act(() => {
    panel.result.current.open();
    panel.result.current.open();
  });
  expect(fetcher).toHaveBeenCalledOnce();
  expect(fetcher.mock.calls[0].slice(0, 2)).toEqual([period, request]);
  expect(fetcher.mock.calls[0][1]).not.toBe(request);
  await act(async () => { wait.finish(example); });
  expect(panel.result.current.state.kind).toBe("ready");
  panel.rerender({ ...props, req: { ...request } });
  expect(panel.result.current.state.kind).toBe("ready");
});

it("times out at 15 seconds and retries independently of the previous response", async () => {
  const old = hold();
  const fresh = hold();
  const fetcher = vi.spyOn(optimizerApi, "explainPlan").mockReturnValueOnce(old.promise).mockReturnValueOnce(fresh.promise);
  const panel = mount();
  act(() => panel.result.current.open());
  await clock(14_999);
  expect(panel.result.current.state.kind).toBe("pending");
  await clock(1);
  expect(panel.result.current.state).toMatchObject({ kind: "error", error: { status: 504 } });
  expect(fetcher.mock.calls[0][2]?.aborted).toBe(true);
  act(() => panel.result.current.retry());
  await act(async () => { old.finish(example); });
  expect(panel.result.current.state.kind).toBe("pending");
  await act(async () => { fresh.finish(example); });
  expect(panel.result.current.state.kind).toBe("ready");
  expect(fetcher).toHaveBeenCalledTimes(2);
});

it("aborts pending requests on collapse, snapshot change, session change and unmount", async () => {
  const wait = hold();
  const fetcher = vi.spyOn(optimizerApi, "explainPlan").mockReturnValue(wait.promise);
  const scheduled = vi.spyOn(globalThis, "setTimeout");
  const cancelled = vi.spyOn(globalThis, "clearTimeout");
  const panel = mount();
  act(() => panel.result.current.open());
  act(() => panel.result.current.close());
  expect(fetcher.mock.calls[0][2]?.aborted).toBe(true);
  expect(panel.result.current.expanded).toBe(false);
  act(() => panel.result.current.open());
  panel.rerender({ ...props, plan: { ...props.plan } });
  expect(fetcher.mock.calls[1][2]?.aborted).toBe(true);
  expect(panel.result.current.state.kind).toBe("idle");
  act(() => panel.result.current.open());
  act(() => login("same-user-new-session"));
  expect(fetcher.mock.calls[2][2]?.aborted).toBe(true);
  act(() => panel.result.current.open());
  act(() => useAuthStore.getState().logout());
  expect(fetcher.mock.calls[3][2]?.aborted).toBe(true);
  act(() => login("another-user"));
  act(() => panel.result.current.open());
  panel.unmount();
  expect(fetcher.mock.calls[4][2]?.aborted).toBe(true);
  await act(async () => { wait.finish(example); });
  const timeouts = scheduled.mock.calls.flatMap((args, index) =>
    args[1] === 15_000 ? [scheduled.mock.results[index].value] : [],
  );
  expect(timeouts).toHaveLength(5);
  for (const timeout of timeouts) expect(cancelled).toHaveBeenCalledWith(timeout);
});

it.each(["success", "error"])("ignores stale %s through A → B → A with the same budget", async (outcome) => {
  const old = hold();
  const newer = hold();
  const fetcher = vi.spyOn(optimizerApi, "explainPlan").mockReturnValueOnce(old.promise).mockReturnValueOnce(newer.promise);
  const panel = mount();
  act(() => panel.result.current.open());
  panel.rerender({ ...props, req: { ...request, ledCount: request.ledCount + 1 } });
  expect(panel.result.current.state.kind).toBe("idle");
  expect(fetcher.mock.calls[0][2]?.aborted).toBe(true);
  panel.rerender(props);
  act(() => panel.result.current.open());
  await act(async () => { newer.finish({ ...example, explanation: { ...example.explanation, textVi: "New explanation" } }); });
  await act(async () => {
    if (outcome === "success") old.finish(example);
    else old.fail(new ApiError(502, "INVALID_PLAN_EXPLANATION", ""));
  });
  expect(panel.result.current.state).toMatchObject({ kind: "ready", explanation: { textVi: "New explanation" } });
  panel.rerender({ ...props, req: { ...request, ledCount: request.ledCount + 1 } });
  panel.rerender(props);
  expect(panel.result.current.state.kind).toBe("idle");
});
