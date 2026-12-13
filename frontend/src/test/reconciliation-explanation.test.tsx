import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import i18n from "@/i18n";
import { organizationApi } from "@/api/organization";
import { reconciliationApi } from "@/api/reconciliation";
import { ReconciliationCard } from "@/pages/dashboard/ReconciliationCard";
import { useAuthStore } from "@/stores/authStore";
import type { AuthResponse, ExplainedReport } from "@/types/domain";
import ambiguous from "./fixtures/b7-ambiguous.json";

const fixture = () => structuredClone(ambiguous) as ExplainedReport;
const initialReport = () => ({
  ...fixture().report,
  checks: [{ ...fixture().report.checks[0], message: "Thông báo lần đầu", messageEn: "First result" }],
});
let client: QueryClient;

beforeEach(async () => {
  await i18n.changeLanguage("vi");
  useAuthStore.getState().setSession({
    accessToken: "mock-viewer",
    refreshToken: "mock",
    user: { id: "reader", organizationId: "org", role: "VIEWER" },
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
  useAuthStore.getState().logout();
  vi.restoreAllMocks();
});

function mount() {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <QueryClientProvider client={client}>
        <ReconciliationCard periodId={fixture().report.periodId} />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

const explainButton = () => screen.getByRole("button", { name: "Kiểm tra lại và giải thích" });
const explanation = () => within(screen.getByRole("region", { name: "Giải thích" }));

it("starts one explicit request, replaces the report and supports bilingual document links", async () => {
  const read = vi.spyOn(reconciliationApi, "report").mockResolvedValue(initialReport());
  let complete!: (value: ExplainedReport) => void;
  const explain = vi.spyOn(reconciliationApi, "explain").mockImplementation(
    () =>
      new Promise((resolve) => {
        complete = resolve;
      }),
  );
  mount();
  await screen.findByText(/Thông báo lần đầu/);
  expect(explain).not.toHaveBeenCalled();
  await act(() => i18n.changeLanguage("en"));
  expect(explain).not.toHaveBeenCalled();
  await act(() => i18n.changeLanguage("vi"));
  act(() => {
    const button = explainButton();
    button.click();
    button.click();
  });
  expect(explain).toHaveBeenCalledTimes(1);
  expect(explainButton()).toHaveAttribute("aria-busy", "true");
  expect(screen.getByRole("button", { name: "Kiểm tra lại" })).toBeDisabled();
  expect(screen.getByText(/Thông báo lần đầu/)).toBeVisible();
  await act(async () => complete(fixture()));
  const current = await screen.findByText(/Có 1\/1 vận đơn cần kiểm tra/);
  expect(screen.queryByText(/Thông báo lần đầu/)).not.toBeInTheDocument();
  fireEvent.click(current);
  expect(read).toHaveBeenCalledTimes(1);
  expect(explanation().getByText("Giải thích theo mẫu")).toBeVisible();
  expect(explanation().getByText(/Đối chiếu bên gửi trên vận đơn/)).toBeVisible();
  const shipment = explanation().getByRole("link", { name: "VD-07.png" });
  expect(shipment.closest("li")).toHaveTextContent(/Vận đơn/);
  expect(shipment).toHaveAttribute("href", "/documents?documentId=00000000-0000-4000-8000-000000000007");
  expect(explanation().getByRole("link", { name: "HD-01.png" }).closest("li")).toHaveTextContent(
    /Hóa đơn cần đối chiếu/,
  );
  expect(screen.queryByRole("link", { name: "Xem chứng từ 1" })).not.toBeInTheDocument();
  expect(screen.getByRole("link", { name: "Xem hoạt động 1" })).toHaveAttribute(
    "href",
    "/activities?activityId=00000000-0000-4000-8000-000000000107",
  );
  expect(screen.getByText("0", { exact: true })).toBeVisible();
  await act(() => i18n.changeLanguage("en"));
  expect(screen.getByText("Template explanation")).toBeVisible();
  expect(screen.getByText(/Compare the shipper/)).toBeVisible();
  expect(explain).toHaveBeenCalledTimes(1);
  fireEvent.click(screen.getByRole("button", { name: "Check again" }));
  await screen.findByText(/First result/);
  expect(screen.queryByText("Template explanation")).not.toBeInTheDocument();
});

it("omits invalid evidence and preserves literal filenames, links without names and coverage hints", async () => {
  const response = fixture();
  const group = response.explanations[0];
  const item = group.items[0];
  const [shipment, invoice] = item.documents;
  item.source = "GEMINI";
  response.report.checks[0].details.skippedNoWeight = 2;
  response.report.checks[0].documentIds.push("bad-id");
  item.documents = [
    { ...shipment, fileName: "<img src=x>" },
    { id: invoice.id, role: "CANDIDATE" },
    { id: "bad-id", role: "SHIPMENT", fileName: "Malformed ID" },
    { id: "00000000-0000-4000-8000-000000000004", role: "CANDIDATE", fileName: "Unknown ID" },
  ];
  group.items.push(
    ...Array.from({ length: 4 }, (_, index) => ({
      ...item,
      key: `SHIPMENT_MATCH:${index + 1}`,
      source: "BACKEND" as const,
      documents: [],
    })),
  );
  group.totalCases = 6;
  response.report.checks.push({
    ...response.report.checks[0],
    code: "ANOMALY_DETECTION",
    message: "Kiểm tra M2",
  });
  response.explanations.push({ ...group, code: "ANOMALY_DETECTION" });
  vi.spyOn(reconciliationApi, "report").mockResolvedValue(initialReport());
  vi.spyOn(reconciliationApi, "explain").mockResolvedValue(response);
  mount();
  fireEvent.click(await screen.findByRole("button", { name: "Kiểm tra lại và giải thích" }));
  fireEvent.click(await screen.findByText(/Có 1\/1 vận đơn cần kiểm tra/));
  expect(explanation().getByText("AI gợi ý bước kiểm tra")).toBeVisible();
  expect(explanation().getByText("Đang dùng thông báo gốc của hệ thống.")).toBeVisible();
  expect(explanation().getByText("Đang hiện 5/6 trường hợp.")).toBeVisible();
  expect(explanation().getByText("Số vận đơn bỏ qua do thiếu khối lượng hợp lệ là 2.")).toBeVisible();
  expect(explanation().getAllByText("Chưa có tệp liên kết cho mục này.")).toHaveLength(4);
  expect(explanation().getByRole("link", { name: "<img src=x>" })).toBeVisible();
  expect(explanation().queryByRole("img")).not.toBeInTheDocument();
  expect(explanation().getByRole("link", { name: "Xem chứng từ 2" })).toHaveAttribute(
    "href",
    `/documents?documentId=${invoice.id}`,
  );
  expect(explanation().getAllByRole("link")).toHaveLength(2);
  fireEvent.click(screen.getByText(/Kiểm tra M2/));
  expect(screen.getAllByRole("region", { name: "Giải thích" })).toHaveLength(1);
});

it("keeps B8 and invites retry when a new explanation fails", async () => {
  vi.spyOn(reconciliationApi, "report").mockResolvedValue(initialReport());
  const explain = vi
    .spyOn(reconciliationApi, "explain")
    .mockResolvedValueOnce(fixture())
    .mockRejectedValueOnce(new Error("Endpoint unavailable"));
  mount();
  fireEvent.click(await screen.findByRole("button", { name: "Kiểm tra lại và giải thích" }));
  fireEvent.click(await screen.findByText(/Có 1\/1 vận đơn cần kiểm tra/));
  expect(explanation().getByText("Giải thích theo mẫu")).toBeVisible();
  fireEvent.click(explainButton());
  const alert = await screen.findByRole("alert");
  expect(alert).toHaveTextContent("Chưa lấy được giải thích mới. Hãy thử lại.");
  expect(screen.getByText(/Có 1\/1 vận đơn cần kiểm tra/)).toBeVisible();
  expect(screen.getByRole("link", { name: "Xem chứng từ 1" })).toBeVisible();
  expect(screen.queryByText("Giải thích theo mẫu")).not.toBeInTheDocument();
  expect(explainButton()).toBeEnabled();
  expect(explain).toHaveBeenCalledTimes(2);
});

it("ignores conflicting explanation groups and keeps the original evidence links", async () => {
  const response = fixture();
  const group = response.explanations[0];
  response.explanations.push({ ...group, status: "PASSED" });
  vi.spyOn(reconciliationApi, "report").mockResolvedValue(initialReport());
  vi.spyOn(reconciliationApi, "explain").mockResolvedValue(response);
  mount();
  fireEvent.click(await screen.findByRole("button", { name: "Kiểm tra lại và giải thích" }));
  fireEvent.click(await screen.findByText(/Có 1\/1 vận đơn cần kiểm tra/));
  expect(screen.queryByRole("region", { name: "Giải thích" })).not.toBeInTheDocument();
  expect(screen.getByRole("link", { name: "Xem chứng từ 1" })).toBeVisible();
});

it("uses the skipped guidance and weight notice without adding an empty evidence link", async () => {
  const response = fixture();
  response.report.status = "SKIPPED";
  response.report.warnings = 0;
  response.report.skipped = 1;
  const item = response.explanations[0].items[0];
  response.report.checks[0] = {
    ...response.report.checks[0],
    status: "SKIPPED",
    actual: null,
    expected: null,
    message: "Chưa có vận đơn đủ dữ liệu",
    documentIds: [],
    details: { skippedNoWeight: 1 },
  };
  response.explanations[0].status = "SKIPPED";
  response.explanations[0].items = [{
    ...item,
    reason: "SKIPPED",
    textVi: "Chưa đủ dữ liệu để kết luận.",
    nextVi: "Kiểm tra vận đơn đầu vào và trường khối lượng hàng.",
    documents: [],
  }];
  vi.spyOn(reconciliationApi, "report").mockResolvedValue(initialReport());
  vi.spyOn(reconciliationApi, "explain").mockResolvedValue(response);
  mount();
  fireEvent.click(await screen.findByRole("button", { name: "Kiểm tra lại và giải thích" }));
  fireEvent.click(await screen.findByText(/Chưa có vận đơn đủ dữ liệu/));
  expect(explanation().getByText("Chưa đủ dữ liệu để kết luận.")).toBeVisible();
  expect(explanation().getByText("Số vận đơn bỏ qua do thiếu khối lượng hợp lệ là 1.")).toBeVisible();
  expect(explanation().queryByRole("link")).not.toBeInTheDocument();
  expect(explanation().queryByText("Chưa có tệp liên kết cho mục này.")).not.toBeInTheDocument();
});
