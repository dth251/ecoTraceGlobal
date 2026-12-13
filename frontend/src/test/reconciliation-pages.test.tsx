import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { DashboardPage } from "@/pages/dashboard/DashboardPage";
import { DocumentsPage } from "@/pages/documents/DocumentsPage";
import { emissionsApi } from "@/api/emissions";
import { activitiesApi } from "@/api/activities";
import { productsApi } from "@/api/products";
import { documentsApi } from "@/api/documents";
import { reconciliationApi } from "@/api/reconciliation";
import { organizationApi } from "@/api/organization";
import { sampleAuthResponse, sampleSummary } from "@/test/fixtures/sample";
import { useAuthStore } from "@/stores/authStore";
import i18n from "@/i18n";
import { useCurrentContext } from "@/hooks/useCurrentContext";
vi.mock("@/hooks/useCurrentContext", () => ({
  useCurrentContext: vi.fn(() => ({ periodId: "p", period: null, isLocked: false })),
}));
// PDF rendering itself is browser-tested; this boundary exposes the selected filename.
vi.mock("@/pages/documents/entry/DocumentViewer", () => ({
  DocumentViewer: ({ fileName }: { fileName: string }) => <p>{fileName}</p>,
}));
let client: QueryClient;
beforeEach(async () => {
  await i18n.changeLanguage("en");
  useAuthStore
    .getState()
    .setSession({ ...sampleAuthResponse, user: { ...sampleAuthResponse.user, role: "VIEWER" } });
  vi.spyOn(emissionsApi, "summary").mockResolvedValue({ ...sampleSummary, totalKg: 0 });
  vi.spyOn(activitiesApi, "list").mockResolvedValue([]);
  vi.spyOn(productsApi, "footprints").mockResolvedValue([]);
  vi.spyOn(documentsApi, "list").mockResolvedValue([
    {
      id: "d",
      periodId: "p",
      fileName: "invoice.png",
      docType: "OTHER",
      status: "ENTERED",
      activityCount: 1,
      uploadedAt: "2026-12-13",
      enteredBy: null,
    },
  ]);
  vi.spyOn(documentsApi, "fileUrl").mockResolvedValue({
    url: "https://example.invalid/image",
    contentType: "image/png",
  });
  vi.spyOn(reconciliationApi, "report").mockResolvedValue({
    periodId: "p",
    industry: "TEXTILE",
    status: "SKIPPED",
    passed: 0,
    warnings: 0,
    failed: 0,
    skipped: 1,
    checks: [],
    checkedAt: "2026-12-13T00:00:00Z",
  });
  vi.spyOn(organizationApi, "effectiveNorms").mockResolvedValue({
    industry: null,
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
function mount(page: React.ReactNode, url = "/dashboard") {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter initialEntries={[url]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <QueryClientProvider client={client}>{page}</QueryClientProvider>
    </MemoryRouter>,
  );
}
it("shows checks on a dashboard with zero emissions", async () => {
  mount(<DashboardPage />);
  await screen.findByRole("heading", { name: "Profile checks" });
  await screen.findByText(/0 passed/);
});
it("lets a viewer inspect the selected document without an entry link", async () => {
  mount(<DocumentsPage />, "/documents?documentId=d");
  await screen.findByRole("region", { name: "View document" });
  expect(screen.queryByRole("link", { name: "Edit" })).not.toBeInTheDocument();
});
it("does not inspect an ID absent from the current period", async () => {
  mount(<DocumentsPage />, "/documents?documentId=foreign");
  await screen.findByText("The selected item is not available in this period.");
  expect(screen.queryByRole("region", { name: "View document" })).not.toBeInTheDocument();
  expect(documentsApi.fileUrl).not.toHaveBeenCalled();
});
it("does not offer editing to SYSTEM_ADMIN", async () => {
  useAuthStore
    .getState()
    .setSession({ ...sampleAuthResponse, user: { ...sampleAuthResponse.user, role: "SYSTEM_ADMIN" } });
  mount(<DocumentsPage />);
  await screen.findByText("invoice.png");
  expect(screen.queryByRole("link", { name: "Edit" })).not.toBeInTheDocument();
});
it("does not offer editing on a locked period", async () => {
  vi.mocked(useCurrentContext).mockReturnValue({ ...useCurrentContext(), isLocked: true });
  useAuthStore.getState().setSession(sampleAuthResponse);
  mount(<DocumentsPage />);
  await screen.findByText("invoice.png");
  expect(screen.queryByRole("link", { name: "Edit" })).not.toBeInTheDocument();
});
