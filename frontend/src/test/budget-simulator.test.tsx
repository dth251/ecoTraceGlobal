import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@/api/client";
import { optimizerApi } from "@/api/optimizer";
import i18n from "@/i18n";
import { BudgetSimulator } from "@/pages/optimizer/BudgetSimulator";
import { useAuthStore } from "@/stores/authStore";
import type { Role } from "@/types/domain";
import type { PlanResponse } from "@/types/planner";

const f = "facility";
const p = "period";
const context = {
  facilityId: f, periodId: p, isLoading: false, isLocked: false,
  facility: { id: f, name: "Test facility", country: "VN", gridRegion: "VN", address: null },
  period: { id: p, facilityId: f, name: "Test period", startDate: "2026-01-01", endDate: "2026-12-31", status: "OPEN" as const },
};
const selected: PlanResponse = {
  facilityId: f, periodId: p, basis: "INVENTORY", mode: "MAX_REDUCTION", status: "OPTIMAL", budgetVnd: 100000000,
  assumption: true, warnings: [{ code: "ASSUMED_DATA" }],
  items: [{ code: "LED_LIGHTING", nameVi: "Đèn LED", nameEn: "LED lights", unit: "bộ đèn", lots: 1, units: 1,
    investmentVnd: 100, annualSavingVnd: 0, annualReductionKg: 60, roofUsedM2: 0,
    assumption: true, assumptions: "Fixture assumption", source: "Fixture source" }],
  totals: { investmentVnd: 100, unspentVnd: 99999900, annualSavingVnd: 0, annualReductionKg: 60, roofUsedM2: 0,
    remainingKg: 940, reductionPct: 6 },
  baselineKg: 1000,
};
function login(role: Role) {
  useAuthStore.getState().setSession({
    accessToken: "test", refreshToken: "test", expiresIn: 900,
    user: { id: "test", role, email: "d3@example.com", organizationId: "org", organizationName: "Org", fullName: "User" },
  });
}
function mount(ctx = context) {
  return render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <BudgetSimulator context={ctx} />
  </QueryClientProvider>);
}

beforeEach(async () => {
  await i18n.changeLanguage("vi");
  login("OWNER");
  vi.spyOn(optimizerApi, "getConstraints").mockResolvedValue({ facilityId: f, budgetVnd: 100000000, roofAreaM2: 60 });
  vi.spyOn(optimizerApi, "plan").mockImplementation((_, body) => Promise.resolve({
    ...selected, basis: body.basis, budgetVnd: body.budgetVnd,
  }));
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  useAuthStore.getState().logout();
});

it("keeps an optional target cap distinct from zero and preserves inputs when infeasible", async () => {
  vi.mocked(optimizerApi.plan).mockImplementation(async (_, body) => ({
    ...selected, ...body, budgetVnd: body.budgetVnd ?? null, items: [], totals: null, status: "INFEASIBLE",
  }));
  mount();
  fireEvent.change(await screen.findByLabelText("Cách tối ưu"), { target: { value: "MIN_COST" } });
  const target = screen.getByLabelText("Mục tiêu giảm (%)");
  fireEvent.change(target, { target: { value: "10,25" } });
  await waitFor(() => expect(optimizerApi.plan).toHaveBeenLastCalledWith(p,
    expect.objectContaining({ mode: "MIN_COST", targetReductionPct: 10.25 }), expect.anything()));
  expect(vi.mocked(optimizerApi.plan).mock.lastCall?.[1]).not.toHaveProperty("budgetVnd");
  expect(await screen.findByText(/Thử giảm mục tiêu\./)).toBeVisible();
  fireEvent.change(screen.getByLabelText(/Trần ngân sách/), { target: { value: "0" } });
  expect(await screen.findByText(/tăng trần ngân sách/)).toBeVisible();
  expect(optimizerApi.plan).toHaveBeenLastCalledWith(p, expect.objectContaining({ budgetVnd: 0 }), expect.anything());
  expect(target).toHaveValue("10,25");
  expect(screen.queryByRole("slider")).not.toBeInTheDocument();
});

it("hides controls by role and waits for matching period and facility", () => {
  login("VIEWER");
  const component = mount();
  expect(screen.queryByRole("slider")).not.toBeInTheDocument();
  act(() => login("SYSTEM_ADMIN"));
  expect(screen.queryByRole("slider")).not.toBeInTheDocument();
  component.unmount();
  login("EDITOR");
  mount({ ...context, period: { ...context.period, facilityId: "other" } });
  expect(screen.getByText(/Chọn nhà máy và kỳ/)).toBeInTheDocument();
  expect(optimizerApi.getConstraints).not.toHaveBeenCalled();
});

it("applies the saved roof, keeps each preview local and renders source, basis and language", async () => {
  mount();
  const view = await screen.findByTestId("budget-result");
  expect(view).toHaveTextContent("Dùng số liệu giả định");
  expect(view).toHaveTextContent("Chưa có thời gian hoàn vốn");
  expect(view).toHaveTextContent("Phát thải trước và sau");
  fireEvent.click(screen.getByText("Chi tiết nguồn và giả định"));
  expect(screen.getByText(/Fixture source/)).toBeVisible();

  const input = screen.getByLabelText("Ngân sách thử (triệu đồng)");
  fireEvent.change(input, { target: { value: "200,000001" } });
  expect(screen.getByRole("slider")).toHaveAttribute("max", "500000000");
  fireEvent.change(input, { target: { value: "50" } });
  expect(screen.getByRole("slider")).toHaveAttribute("max", "500000000");
  fireEvent.click(screen.getByRole("button", { name: "Đặt lại" }));
  expect(input).toHaveValue("100");
  expect(screen.getByRole("slider")).toHaveAttribute("max", "200000000");

  fireEvent.change(screen.getByLabelText("Cơ sở tính"), { target: { value: "EQUIPMENT_ONLY" } });
  await waitFor(() => expect(screen.getByTestId("budget-result")).not.toHaveTextContent("Phát thải trước và sau"));
  expect(screen.getByText(/Chưa đối chiếu mức tiêu thụ thực tế/)).toBeInTheDocument();
  const calls = vi.mocked(optimizerApi.plan).mock.calls.length;
  await act(async () => { await i18n.changeLanguage("en"); });
  expect(screen.getByRole("heading", { name: "Budget simulator" })).toBeInTheDocument();
  expect(screen.getByText("LED lights")).toBeVisible();
  expect(optimizerApi.plan).toHaveBeenCalledTimes(calls);
});

it("handles missing constraints, entered zero, an empty plan and retries", async () => {
  vi.mocked(optimizerApi.getConstraints).mockRejectedValueOnce(new ApiError(503, "NETWORK_ERROR", ""))
    .mockResolvedValueOnce({ facilityId: f, roofAreaM2: 60 });
  vi.mocked(optimizerApi.plan).mockRejectedValueOnce(new ApiError(503, "PLANNER_UNAVAILABLE", ""))
    .mockResolvedValueOnce({
      ...selected, budgetVnd: 0, items: [], warnings: [{ code: "NO_SELECTION" }],
      totals: { investmentVnd: 0, unspentVnd: 0, annualSavingVnd: 0, annualReductionKg: 0, roofUsedM2: 0 },
    });
  mount();
  await screen.findByText("Không tải được cấu hình nhà máy.");
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  const input = await screen.findByLabelText("Ngân sách thử (triệu đồng)");
  expect(input).toHaveValue("");
  expect(optimizerApi.plan).not.toHaveBeenCalled();
  fireEvent.change(input, { target: { value: "0" } });
  await screen.findByText(/Chưa kết nối được bộ tính/);
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  expect(await screen.findByTestId("budget-result")).toHaveAttribute("data-budget", "0");
  expect(screen.getByText(/Chưa chọn được giải pháp/)).toBeInTheDocument();
  fireEvent.change(input, { target: { value: "-1" } });
  expect(input).toHaveAttribute("aria-invalid", "true");
  expect(screen.queryByTestId("budget-result")).not.toBeInTheDocument();
});

it("uses a saved zero budget and a deliberate annual projection for a monthly period", async () => {
  vi.mocked(optimizerApi.getConstraints).mockResolvedValueOnce({ facilityId: f, budgetVnd: 0, roofAreaM2: 60 });
  mount({ ...context, period: { ...context.period, endDate: "2026-01-31" } });
  expect(await screen.findByTestId("budget-result")).toHaveAttribute("data-budget", "0");
  expect(optimizerApi.plan).toHaveBeenLastCalledWith(p, expect.objectContaining({ basis: "EQUIPMENT_ONLY" }), expect.any(AbortSignal));
  fireEvent.change(screen.getByLabelText("Cơ sở tính"), { target: { value: "PROJECT_MONTHS" } });
  expect(screen.getByText(/Ước tính năm từ 1 tháng/)).toBeVisible();
  await waitFor(() => expect(optimizerApi.plan).toHaveBeenLastCalledWith(
    p, expect.objectContaining({ basis: "PROJECT_MONTHS" }), expect.any(AbortSignal),
  ));
});
