import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import i18n from "@/i18n";
import { FacilityConstraintsForm } from "@/pages/optimizer/FacilityConstraintsForm";
import { facilitiesApi } from "@/api/facilities";
import { optimizerApi } from "@/api/optimizer";
import { keys } from "@/queries/keys";
import { useAuthStore } from "@/stores/authStore";
import { sampleAuthResponse, sampleFacilities } from "@/test/fixtures/sample";
import type { OptimizerConstraint, Role } from "@/types/domain";
const empty = (facilityId: string): OptimizerConstraint => ({
  facilityId,
  roofAreaM2: null,
  budgetVnd: null,
  targetReductionPct: null,
  targetYear: null,
  note: null,
});
let client: QueryClient;
function mount(role: Role = "OWNER") {
  useAuthStore.getState().setSession({ ...sampleAuthResponse, user: { ...sampleAuthResponse.user, role } });
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <QueryClientProvider client={client}>
        <FacilityConstraintsForm />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}
beforeEach(async () => {
  await i18n.changeLanguage("en");
  vi.spyOn(facilitiesApi, "list").mockResolvedValue([
    ...sampleFacilities,
    { ...sampleFacilities[0], id: "fac-2", name: "Second" },
  ]);
  vi.spyOn(optimizerApi, "constraints").mockImplementation(async (id) => empty(id));
  vi.spyOn(optimizerApi, "updateConstraints").mockImplementation(async (id, body) => ({
    ...body,
    facilityId: id,
  }));
});
afterEach(() => {
  cleanup();
  client?.clear();
  vi.restoreAllMocks();
  useAuthStore.getState().logout();
});
it.each(["OWNER", "EDITOR", "VIEWER", "SYSTEM_ADMIN"] as const)(
  "enforces write controls for %s",
  async (role) => {
    mount(role);
    await screen.findByLabelText("Roof area (m²)");
    const write = role === "OWNER" || role === "EDITOR";
    expect((screen.getByLabelText("Roof area (m²)") as HTMLInputElement).disabled).toBe(!write);
    expect(!!screen.queryByRole("button", { name: "Save constraints" })).toBe(write);
  },
);
it("saves and reloads zero and an exact decimal", async () => {
  mount();
  await screen.findByLabelText("Roof area (m²)");
  fireEvent.change(screen.getByLabelText("Budget (VND)"), { target: { value: "9007199254740993.25" } });
  fireEvent.change(screen.getByLabelText("Roof area (m²)"), { target: { value: "0" } });
  fireEvent.click(screen.getByRole("button", { name: "Save constraints" }));
  await screen.findByText(/Saved for this facility/);
  expect(optimizerApi.updateConstraints).toHaveBeenCalledWith(
    "fac-1",
    expect.objectContaining({ budgetVnd: "9007199254740993.25", roofAreaM2: "0", targetYear: null }),
  );
  expect(screen.getByLabelText("Budget (VND)")).toHaveValue("9007199254740993.25");
});
it("refreshes the simulator defaults only for the saved facility", async () => {
  mount();
  const { sessionVersion, user } = useAuthStore.getState();
  const current = keys.budgetConstraints(sessionVersion, user!.id, "fac-1");
  const other = keys.budgetConstraints(sessionVersion, user!.id, "fac-2");
  client.setQueryData(current, { budgetVnd: 100 });
  client.setQueryData(other, { budgetVnd: 200 });
  fireEvent.change(await screen.findByLabelText("Budget (VND)"), { target: { value: "42" } });
  fireEvent.click(screen.getByRole("button", { name: "Save constraints" }));
  await screen.findByText(/Saved for this facility/);
  expect(client.getQueryState(current)?.isInvalidated).toBe(true);
  expect(client.getQueryState(other)?.isInvalidated).toBe(false);
});
it("requires confirmation to discard a draft when switching facilities", async () => {
  const confirm = vi.spyOn(window, "confirm").mockReturnValue(false);
  mount();
  await screen.findByLabelText("Roof area (m²)");
  fireEvent.change(screen.getByLabelText("Budget (VND)"), { target: { value: "42" } });
  fireEvent.change(screen.getByLabelText("Facility"), { target: { value: "fac-2" } });
  expect(screen.getByLabelText("Budget (VND)")).toHaveValue("42");
  confirm.mockReturnValue(true);
  fireEvent.change(screen.getByLabelText("Facility"), { target: { value: "fac-2" } });
  await waitFor(() => expect(screen.getByLabelText("Budget (VND)")).toHaveValue(""));
});
it("keeps draft after a save error", async () => {
  vi.mocked(optimizerApi.updateConstraints).mockRejectedValue(new Error("offline"));
  mount();
  await screen.findByLabelText("Budget (VND)");
  fireEvent.change(screen.getByLabelText("Budget (VND)"), { target: { value: "42" } });
  fireEvent.click(screen.getByRole("button", { name: "Save constraints" }));
  await screen.findByRole("alert");
  expect(screen.getByLabelText("Budget (VND)")).toHaveValue("42");
});
it("provides a settings link when no facilities exist", async () => {
  vi.mocked(facilitiesApi.list).mockResolvedValue([]);
  mount();
  expect(await screen.findByRole("link", { name: "Add a facility" })).toHaveAttribute("href", "/settings");
});
it("does not apply a late load from the previous facility", async () => {
  let finish!: (v: OptimizerConstraint) => void;
  vi.mocked(optimizerApi.constraints).mockImplementation((id) =>
    id === "fac-1"
      ? new Promise((r) => {
          finish = r;
        })
      : Promise.resolve({ ...empty(id), budgetVnd: "20" }),
  );
  mount();
  await waitFor(() => expect(finish).toBeTypeOf("function"));
  fireEvent.change(screen.getByLabelText("Facility"), { target: { value: "fac-2" } });
  await screen.findByLabelText("Budget (VND)");
  await act(async () => finish({ ...empty("fac-1"), budgetVnd: "99" }));
  expect(screen.getByLabelText("Budget (VND)")).toHaveValue("20");
});
it("clears the form on logout", async () => {
  mount();
  await screen.findByLabelText("Budget (VND)");
  act(() => useAuthStore.getState().logout());
  expect(screen.queryByLabelText("Budget (VND)")).not.toBeInTheDocument();
});
it.each(["constraints", "facilities"])(
  "keeps a dirty draft on a failed background %s refetch",
  async (source) => {
    mount();
    await screen.findByLabelText("Budget (VND)");
    fireEvent.change(screen.getByLabelText("Budget (VND)"), { target: { value: "42" } });
    if (source === "constraints") vi.mocked(optimizerApi.constraints).mockRejectedValue(new Error("offline"));
    else vi.mocked(facilitiesApi.list).mockRejectedValue(new Error("offline"));
    await act(async () => {
      await client.invalidateQueries({
        queryKey: source === "constraints" ? ["optimizer-constraints"] : ["facilities"],
      });
    });
    await screen.findByRole("alert");
    expect(screen.getByLabelText("Budget (VND)")).toHaveValue("42");
    expect(screen.getByRole("button", { name: "Save constraints" })).toBeDisabled();
  },
);
it("adopts a successful fresh read while the cached editor is pristine", async () => {
  mount();
  await screen.findByLabelText("Budget (VND)");
  vi.mocked(optimizerApi.constraints).mockImplementation(async (id) => ({ ...empty(id), budgetVnd: "88" }));
  await act(async () => {
    await client.invalidateQueries({ queryKey: ["optimizer-constraints"] });
  });
  await waitFor(() => expect(screen.getByLabelText("Budget (VND)")).toHaveValue("88"));
});
it("keeps dirty fields when a fresh read succeeds", async () => {
  mount();
  await screen.findByLabelText("Budget (VND)");
  fireEvent.change(screen.getByLabelText("Budget (VND)"), { target: { value: "42" } });
  vi.mocked(optimizerApi.constraints).mockImplementation(async (id) => ({ ...empty(id), budgetVnd: "88" }));
  await act(async () => {
    await client.invalidateQueries({ queryKey: ["optimizer-constraints"] });
  });
  expect(screen.getByLabelText("Budget (VND)")).toHaveValue("42");
});
