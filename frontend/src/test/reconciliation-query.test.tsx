import { createElement } from "react";
import { act, cleanup, renderHook, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { useReconciliation } from "@/queries/useReconciliation";
import { reconciliationApi } from "@/api/reconciliation";
import { useAuthStore } from "@/stores/authStore";
import type { AuthResponse, ReconciliationReport } from "@/types/domain";

const report = (periodId: string): ReconciliationReport => ({
  periodId,
  industry: "TEXTILE",
  status: "PASSED",
  passed: 1,
  warnings: 0,
  failed: 0,
  skipped: 0,
  checkedAt: "2026-12-13T00:00:00Z",
  checks: [
    {
      code: "MATERIAL",
      status: "PASSED",
      message: "Đạt",
      messageEn: "Passed",
      expected: null,
      actual: 0,
      unit: "t",
      details: {},
      activityIds: [],
      documentIds: [],
    },
  ],
});
const login = (org: string) =>
  useAuthStore
    .getState()
    .setSession({
      accessToken: org,
      refreshToken: org,
      user: { id: org, organizationId: org, role: "OWNER" },
    } as AuthResponse);
let client: QueryClient;
function mount(period: string | null) {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return renderHook(({ id }) => useReconciliation(id), {
    initialProps: { id: period },
    wrapper: ({ children }) => createElement(QueryClientProvider, { client }, children),
  });
}
beforeEach(() => login("A"));
afterEach(() => {
  cleanup();
  client?.clear();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  useAuthStore.getState().logout();
});
it("does not fetch without a period", async () => {
  const read = vi.spyOn(reconciliationApi, "report").mockResolvedValue(report("A"));
  const { result } = mount(null);
  expect(result.current.fetchStatus).toBe("idle");
  expect(read).not.toHaveBeenCalled();
});
it("isolates period and session from late responses", async () => {
  let finish!: (v: ReconciliationReport) => void;
  vi.spyOn(reconciliationApi, "report").mockImplementation((id) =>
    id === "A"
      ? new Promise((r) => {
          finish = r;
        })
      : Promise.resolve(report(id)),
  );
  const { result, rerender } = mount("A");
  await waitFor(() => expect(finish).toBeTypeOf("function"));
  rerender({ id: "B" });
  await waitFor(() => expect(result.current.data?.periodId).toBe("B"));
  await act(async () => finish(report("A")));
  expect(result.current.data?.periodId).toBe("B");
  act(() => login("other"));
  expect(result.current.data).toBeUndefined();
  await waitFor(() => expect(result.current.isSuccess).toBe(true));
});
it("preserves zero and null through the API", async () => {
  vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(JSON.stringify(report("A")))));
  const value = await reconciliationApi.report("A");
  expect(value.checks[0].actual).toBe(0);
  expect(value.checks[0].expected).toBeNull();
  expect(fetch).toHaveBeenCalledWith(
    expect.stringContaining("/reconciliation?periodId=A"),
    expect.anything(),
  );
});
