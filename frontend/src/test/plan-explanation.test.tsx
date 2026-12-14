import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@/api/client";
import { optimizerApi } from "@/api/optimizer";
import i18n from "@/i18n";
import { PlanExplanationPanel } from "@/pages/optimizer/PlanExplanationPanel";
import { isExplainedPlan, samePlanJson } from "@/pages/optimizer/planExplanation";
import { useAuthStore } from "@/stores/authStore";
import type { ExplainedPlan, PlanRequest, PlanResponse } from "@/types/planner";

const fixture = (file: string) => JSON.parse(readFileSync(resolve(process.cwd(), "../ai-service/tests/fixtures/d6", file), "utf8"));
const example = fixture("explained-100m.json") as ExplainedPlan;
const request = fixture("plan-request.json") as PlanRequest;
const explainButton = () => screen.getByRole("button", { name: "Giải thích kế hoạch" });

function mount(body = request, plan = example.plan) {
  const refresh = vi.fn();
  return {
    refresh,
    ...render(<>
      <p>Budget result</p>
      <PlanExplanationPanel periodId={plan.periodId} request={body} plan={plan} onRefreshPlan={refresh} />
    </>),
  };
}

beforeEach(async () => {
  await i18n.changeLanguage("vi");
  useAuthStore.getState().setSession({
    accessToken: "fixture", refreshToken: "fixture", expiresIn: 1,
    user: { id: "owner", organizationId: "org", organizationName: "Fixture", fullName: "Owner", email: "owner@example.test", role: "OWNER" },
  });
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  useAuthStore.getState().logout();
});

it("shows the returned template in both languages and reopens it without fetching again", async () => {
  const fetcher = vi.spyOn(optimizerApi, "explainPlan").mockResolvedValue(example);
  mount();
  expect(fetcher).not.toHaveBeenCalled();
  await act(async () => { fireEvent.click(explainButton()); });
  expect(fetcher).toHaveBeenCalledWith(example.plan.periodId, request, expect.any(AbortSignal));
  expect(screen.getByText("Diễn giải theo mẫu")).toHaveAttribute("data-source", "TEMPLATE");
  expect(screen.getByText(example.explanation.textVi, { normalizer: (text) => text })).toBeVisible();
  const collapse = screen.getByRole("button", { name: "Thu gọn" });
  expect(document.getElementById(collapse.getAttribute("aria-controls")!)).toBeVisible();
  expect(collapse).toHaveAttribute("aria-expanded", "true");
  fireEvent.click(collapse);
  const reopen = screen.getByRole("button", { name: "Xem lại giải thích" });
  expect(reopen).toHaveFocus();
  expect(reopen).toHaveAttribute("aria-expanded", "false");
  fireEvent.click(reopen);
  await act(async () => { await i18n.changeLanguage("en"); });
  expect(screen.getByText("Template explanation")).toBeVisible();
  expect(screen.getByText(example.explanation.textEn, { normalizer: (text) => text })).toBeVisible();
  expect(fetcher).toHaveBeenCalledTimes(1);
});

it("keeps the fallback readable as plain text and never parses markup", async () => {
  const html = '<button onclick="throw 0">Just text</button>';
  vi.spyOn(optimizerApi, "explainPlan").mockResolvedValue({
    ...example, explanation: { ...example.explanation, source: "FALLBACK", textVi: html },
  });
  mount();
  await act(async () => { fireEvent.click(explainButton()); });
  expect(screen.getByText(html)).toBeVisible();
  expect(screen.queryByRole("button", { name: "Just text" })).not.toBeInTheDocument();
  expect(screen.getByText("Diễn giải dự phòng")).toHaveAttribute("data-source", "FALLBACK");
  expect(screen.queryByRole("alert")).not.toBeInTheDocument();
});

it("lets an editor read an empty or infeasible plan notice", async () => {
  const user = useAuthStore.getState().user!;
  useAuthStore.setState({ user: { ...user, role: "EDITOR" } });
  const { totals, macc, ...fields } = example.plan;
  const plan: PlanResponse = { ...fields, status: "INFEASIBLE", mode: "MIN_COST", items: [] };
  expect(totals).toBeDefined();
  expect(macc).toBeDefined();
  const explanation = { source: "TEMPLATE", layout: "NOTICE", focus: "NONE", textVi: "Không có phương án.", textEn: "No plan." } as const;
  vi.spyOn(optimizerApi, "explainPlan").mockResolvedValue({ plan, explanation });
  mount({ ...request, mode: "MIN_COST" }, plan);
  await act(async () => { fireEvent.click(explainButton()); });
  expect(screen.getByText(explanation.textVi)).toBeVisible();
});

it("hides the panel for a viewer", () => {
  const user = useAuthStore.getState().user!;
  useAuthStore.setState({ user: { ...user, role: "VIEWER" } });
  const fetcher = vi.spyOn(optimizerApi, "explainPlan");
  mount();
  expect(screen.queryByTestId("plan-explanation")).not.toBeInTheDocument();
  expect(fetcher).not.toHaveBeenCalled();
});

it.each([
  ["targetMet", (a: PlanResponse) => ({ ...a, targetMet: true })],
  ["units", (a: PlanResponse) => ({ ...a, items: a.items.map((item) => ({ ...item, units: item.units + 1 })) })],
  ["assumption", (a: PlanResponse) => ({ ...a, assumption: false })],
  ["macc", (a: PlanResponse) => ({ ...a, macc: null })],
  ["warnings", (a: PlanResponse) => ({ ...a, warnings: [] })],
  ["periodId", (a: PlanResponse) => ({ ...a, periodId: request.facilityId })],
] as const)("requires recalculation if %s changed in the second plan", async (_, change) => {
  vi.spyOn(optimizerApi, "explainPlan").mockResolvedValue({ ...example, plan: change(example.plan) });
  const { refresh } = mount();
  await act(async () => { fireEvent.click(explainButton()); });
  expect(screen.getByRole("status")).toHaveTextContent("Kế hoạch đã thay đổi");
  expect(screen.queryByText("Diễn giải theo mẫu")).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Tính lại kế hoạch" }));
  expect(refresh).toHaveBeenCalledOnce();
});

it.each([
  { ...example.explanation, textEn: undefined },
  { ...example.explanation, source: "UNKNOWN" },
  { ...example.explanation, layout: "NOTICE", focus: "NONE" },
  { ...example.explanation, textEn: " " },
  { ...example.explanation, textEn: "a".repeat(2401) },
])("rejects an invalid explanation and retries only after a click", async (explanation) => {
  const fetcher = vi.spyOn(optimizerApi, "explainPlan").mockResolvedValueOnce({ ...example, explanation } as ExplainedPlan)
    .mockResolvedValue(example);
  const { refresh } = mount();
  await act(async () => { fireEvent.click(explainButton()); });
  expect(screen.getByRole("alert")).toHaveTextContent("Chưa thể tải giải thích.");
  expect(screen.getByText("Budget result")).toBeVisible();
  expect(fetcher).toHaveBeenCalledOnce();
  await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Thử lại" })); });
  expect(fetcher).toHaveBeenCalledTimes(2);
  expect(refresh).not.toHaveBeenCalled();
  expect(screen.getByText("Diễn giải theo mẫu")).toBeVisible();
});

it.each([
  [400, "VALIDATION_ERROR", "Kiểm tra các giá trị đã nhập."],
  [401, "UNAUTHORIZED", "Đăng nhập lại"],
  [403, "FORBIDDEN", "Tài khoản chưa có quyền"],
  [404, "NOT_FOUND", "Chọn lại nhà máy"],
  [422, "BASELINE_UNAVAILABLE", "Chọn kỳ đã tính đủ phát thải để đánh giá mục tiêu."],
  [500, "INTERNAL_ERROR", "Chưa thể tải giải thích."],
] as const)("displays a localized message for %s while retaining the original plan", async (status, code, message) => {
  vi.spyOn(optimizerApi, "explainPlan").mockRejectedValue(new ApiError(status, code, "Private raw message"));
  mount({ ...request, mode: "MIN_COST" });
  await act(async () => { fireEvent.click(explainButton()); });
  expect(screen.getByRole("alert")).toHaveTextContent(message);
  expect(screen.queryByText("Private raw message")).not.toBeInTheDocument();
  expect(screen.getByText("Budget result")).toBeVisible();
  expect(!!screen.queryByRole("button", { name: "Thử lại" })).toBe(status >= 500);
  expect(!!screen.queryByRole("button", { name: "Tính lại kế hoạch" })).toBe(status === 400 || status === 422);
});

it("compares parsed JSON independently of key order and retains missing fields, precision and array order", () => {
  expect(isExplainedPlan(example)).toBe(true);
  const reordered = JSON.parse(JSON.stringify(example.plan, (_, value) =>
    value && typeof value === "object" && !Array.isArray(value)
      ? Object.fromEntries(Object.entries(value).reverse()) : value));
  expect(samePlanJson(example.plan, reordered)).toBe(true);
  expect(samePlanJson({ value: 5 }, { value: "5" })).toBe(false);
  expect(samePlanJson({}, { v: null })).toBe(false);
  expect(samePlanJson(1, 1.00001)).toBe(false);
  expect(samePlanJson(NaN, NaN)).toBe(false);
  expect(samePlanJson(example.plan.items, [...example.plan.items].reverse())).toBe(false);
});
