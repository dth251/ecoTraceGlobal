import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, renderHook, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { reconciliationApi } from "@/api/reconciliation";
import { industrySessionKey } from "@/queries/useIndustryProfile";
import { useReconciliation } from "@/queries/useReconciliation";
import { useReconciliationExplanation } from "@/queries/useReconciliationExplanation";
import { keys } from "@/queries/keys";
import { useAuthStore } from "@/stores/authStore";
import type { AuthResponse, ExplainedReport, ReconciliationView } from "@/types/domain";
import ambiguous from "./fixtures/b7-ambiguous.json";

let client: QueryClient;
const response = (id: string): ExplainedReport => ({
  ...(structuredClone(ambiguous) as ExplainedReport),
  report: { ...ambiguous.report, periodId: id } as ExplainedReport["report"],
});

function login(org: string) {
  useAuthStore.getState().setSession({
    accessToken: org,
    refreshToken: org,
    user: { id: "reader", organizationId: org, role: "VIEWER" },
  } as AuthResponse);
}
function mount() {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return renderHook(
    ({ id }) => {
      const query = useReconciliation(id);
      const action = useReconciliationExplanation(id, query);
      return { query, action };
    },
    {
      initialProps: { id: "A" },
      wrapper: ({ children }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>,
    },
  );
}
function deferredPost() {
  let resolve!: (value: ExplainedReport) => void;
  let reject!: (error: Error) => void;
  const pending = new Promise<ExplainedReport>((yes, no) => {
    resolve = yes;
    reject = no;
  });
  const call = vi.spyOn(reconciliationApi, "explain").mockReturnValue(pending);
  return { call, resolve, reject };
}

beforeEach(() => {
  login("first-org");
  vi.spyOn(reconciliationApi, "report").mockImplementation(async (id) => response(id).report);
});
afterEach(() => {
  cleanup();
  client?.clear();
  useAuthStore.getState().logout();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

it("ignores a response that arrives after A → B → A, even when the request ignores its abort signal", async () => {
  const post = deferredPost();
  const { result, rerender } = mount();
  await waitFor(() => expect(result.current.action.canExplain).toBe(true));
  act(() => {
    void result.current.action.explain();
  });
  const signal = post.call.mock.calls[0][1];
  rerender({ id: "B" });
  await waitFor(() => expect(result.current.query.data?.periodId).toBe("B"));
  expect(signal.aborted).toBe(true);
  rerender({ id: "A" });
  await waitFor(() => expect(result.current.action.canExplain).toBe(true));
  await act(async () => post.resolve(response("A")));
  expect(result.current.query.data?.explanations).toBeUndefined();
  expect(result.current.action.failed).toBe(false);
});

it("clears a pending request when the organization changes and ignores its late failure", async () => {
  const post = deferredPost();
  const { result } = mount();
  await waitFor(() => expect(result.current.action.canExplain).toBe(true));
  act(() => {
    void result.current.action.explain();
  });
  const oldKey = keys.reconciliation(industrySessionKey(), "A");
  const signal = post.call.mock.calls[0][1];
  act(() => useAuthStore.getState().logout());
  expect(result.current.query.data).toBeUndefined();
  expect(signal.aborted).toBe(true);
  act(() => login("second-org"));
  await waitFor(() => expect(result.current.action.canExplain).toBe(true));
  await act(async () => post.reject(new Error("NETWORK_ERROR")));
  expect(result.current.action.failed).toBe(false);
  expect(result.current.query.data?.explanations).toBeUndefined();
  expect(client.getQueryData<ReconciliationView>(oldKey)?.explanations).toBeUndefined();
});

it("drops a stale POST when a newer GET finishes", async () => {
  const post = deferredPost();
  const { result } = mount();
  await waitFor(() => expect(result.current.action.canExplain).toBe(true));
  act(() => {
    void result.current.action.explain();
  });
  const replacement = { ...response("A").report, checkedAt: "2026-12-18T01:00:00Z" };
  vi.mocked(reconciliationApi.report).mockResolvedValueOnce(replacement);
  await act(async () => {
    await result.current.query.refetch();
  });
  expect(post.call.mock.calls[0][1].aborted).toBe(true);
  await act(async () => post.resolve(response("A")));
  await waitFor(() => expect(result.current.query.data).toEqual(replacement));
  expect(result.current.action.running).toBe(false);
});

it.each([
  ["a mismatched period", () => response("B")],
  ["an invalid envelope", () => ({ explanations: [] }) as unknown as ExplainedReport],
])("rejects %s and keeps the report", async (_, build) => {
  const post = vi.spyOn(reconciliationApi, "explain").mockResolvedValue(build());
  const { result } = mount();
  await waitFor(() => expect(result.current.action.canExplain).toBe(true));
  await act(async () => result.current.action.explain());
  expect(post).toHaveBeenCalledTimes(1);
  expect(result.current.action.failed).toBe(true);
  expect(result.current.query.data?.periodId).toBe("A");
  expect(result.current.query.data?.explanations).toBeUndefined();
});

it("disables POST on a failed refresh with a cached GET", async () => {
  const post = deferredPost();
  const { result } = mount();
  await waitFor(() => expect(result.current.action.canExplain).toBe(true));
  vi.mocked(reconciliationApi.report).mockRejectedValueOnce(new Error("offline"));
  await act(async () => {
    await result.current.query.refetch();
  });
  await waitFor(() => expect(result.current.query.isError).toBe(true));
  expect(result.current.query.data).toBeDefined();
  expect(result.current.action.canExplain).toBe(false);
  await act(async () => result.current.action.explain());
  expect(post.call).not.toHaveBeenCalled();
});

it("aborts on unmount and leaves the cache unchanged", async () => {
  const post = deferredPost();
  const { result, unmount } = mount();
  await waitFor(() => expect(result.current.action.canExplain).toBe(true));
  act(() => {
    void result.current.action.explain();
  });
  const key = keys.reconciliation(industrySessionKey(), "A");
  unmount();
  expect(post.call.mock.calls[0][1].aborted).toBe(true);
  await act(async () => post.resolve(response("A")));
  expect(client.getQueryData<ReconciliationView>(key)?.explanations).toBeUndefined();
});

it("posts the encoded period and the current token with no body", async () => {
  const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify(response("A & B"))));
  vi.stubGlobal("fetch", fetchMock);
  const controller = new AbortController();
  expect(await reconciliationApi.explain("A & B", controller.signal)).toEqual(response("A & B"));
  expect(fetchMock).toHaveBeenCalledExactlyOnceWith(
    "/api/v1/reconciliation/explain?periodId=A%20%26%20B",
    expect.objectContaining({
      method: "POST",
      signal: controller.signal,
      headers: expect.objectContaining({ Authorization: "Bearer first-org" }),
    }),
  );
  expect(fetchMock.mock.calls[0][1]).not.toHaveProperty("body");
});
