import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import i18n from "@/i18n";
import { ReconciliationCard } from "@/pages/dashboard/ReconciliationCard";
import { reconciliationApi } from "@/api/reconciliation";
import { organizationApi } from "@/api/organization";
import { useAuthStore } from "@/stores/authStore";
import type { AuthResponse, CheckStatus, ReconciliationReport } from "@/types/domain";
let client: QueryClient;
const value = (status: CheckStatus = "PASSED"): ReconciliationReport => ({
  periodId: "p",
  industry: "TEXTILE",
  status,
  passed: 1,
  warnings: 0,
  failed: 0,
  skipped: 1,
  checkedAt: "2026-12-13T00:00:00Z",
  checks: [
    {
      code: "MATERIAL",
      status,
      message: "Đối chiếu vật chất",
      messageEn: "Material balance",
      actual: 0,
      expected: null,
      unit: "t",
      details: {},
      documentIds: ["doc"],
      activityIds: ["act"],
    },
  ],
});
beforeEach(async () => {
  await i18n.changeLanguage("en");
  useAuthStore
    .getState()
    .setSession({
      accessToken: "x",
      refreshToken: "x",
      user: { id: "u", organizationId: "o", role: "VIEWER" },
    } as AuthResponse);
  vi.spyOn(organizationApi, "effectiveNorms").mockResolvedValue({
    industry: "TEXTILE",
    norms: {},
    thresholds: {},
  });
});
afterEach(() => {
  cleanup();
  client?.clear();
  vi.restoreAllMocks();
  useAuthStore.getState().logout();
});
function mount() {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <QueryClientProvider client={client}>
        <ReconciliationCard periodId="p" />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}
it.each(["PASSED", "WARNING", "FAILED", "SKIPPED"] as const)(
  "renders server status %s and incomplete coverage",
  async (status) => {
    vi.spyOn(reconciliationApi, "report").mockResolvedValue(value(status));
    mount();
    await screen.findByText(/Material balance/);
    expect(screen.getByText(/Some checks could not run/)).toBeVisible();
    fireEvent.click(screen.getByText(/Material balance/));
    expect(screen.getByText("0 t")).toBeVisible();
    expect(screen.getByRole("link", { name: /View document/ })).toHaveAttribute(
      "href",
      "/documents?documentId=doc",
    );
    expect(screen.getByRole("link", { name: /View activity/ })).toHaveAttribute(
      "href",
      "/activities?activityId=act",
    );
  },
);
it("keeps the previous timestamp labelled after a failed refresh", async () => {
  vi.spyOn(reconciliationApi, "report")
    .mockResolvedValueOnce(value())
    .mockRejectedValue(new Error("offline"));
  mount();
  await screen.findByText(/Material balance/);
  const old = screen.getByRole("time").textContent;
  fireEvent.click(screen.getByRole("button", { name: "Check again" }));
  await screen.findByRole("alert");
  expect(screen.getByRole("time").textContent).toBe(old);
  expect(screen.getByText(/Previous result/)).toBeVisible();
});
it("does not show the old report after logout", async () => {
  vi.spyOn(reconciliationApi, "report").mockResolvedValue(value());
  mount();
  await screen.findByText(/Material balance/);
  act(() => useAuthStore.getState().logout());
  await waitFor(() => expect(screen.queryByText(/Material balance/)).not.toBeInTheDocument());
});
it("uses the Vietnamese server explanation", async () => {
  await i18n.changeLanguage("vi");
  vi.spyOn(reconciliationApi, "report").mockResolvedValue(value());
  mount();
  await screen.findByText(/Đối chiếu vật chất/);
  expect(screen.queryByText(/Material balance/)).not.toBeInTheDocument();
});
