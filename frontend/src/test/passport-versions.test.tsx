import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { PassportLifecycleActions } from "@/pages/passports/PassportLifecycleActions";
import { PassportVersionLinks } from "@/pages/passports/PassportVersionLinks";
import { passportsApi } from "@/api/passports";
import { useAuthStore } from "@/stores/authStore";
import { sampleAuthResponse, samplePassports } from "@/test/fixtures/sample";
import type { Passport, Role } from "@/types/domain";
import i18n from "@/i18n";
let client: QueryClient;
const original = {
  ...samplePassports[0],
  versionNumber: 1,
  latestPublicCode: samplePassports[0].publicCode,
  previousPublicCode: null,
  replacementPublicCode: null,
};
beforeEach(async () => {
  await i18n.changeLanguage("en");
  vi.spyOn(passportsApi, "replace").mockResolvedValue({ ...original, versionNumber: 2 });
  vi.spyOn(passportsApi, "revoke").mockResolvedValue(undefined);
});
afterEach(() => {
  cleanup();
  client?.clear();
  vi.restoreAllMocks();
  useAuthStore.getState().logout();
});
function mount(role: Role = "OWNER", onChanged = vi.fn(), passport: Passport = original) {
  useAuthStore.getState().setSession({ ...sampleAuthResponse, user: { ...sampleAuthResponse.user, role } });
  client = new QueryClient();
  render(
    <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <QueryClientProvider client={client}>
        <PassportLifecycleActions passport={passport} onChanged={onChanged} />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}
it.each(["EDITOR", "VIEWER", "SYSTEM_ADMIN"] as const)("does not offer lifecycle writes to %s", (role) => {
  mount(role);
  expect(screen.queryByRole("button", { name: "Issue replacement" })).not.toBeInTheDocument();
  expect(screen.queryByRole("button", { name: "Revoke" })).not.toBeInTheDocument();
});
it("requires an explicit reason and confirmation", async () => {
  mount();
  fireEvent.click(screen.getByRole("button", { name: "Issue replacement" }));
  expect(passportsApi.replace).not.toHaveBeenCalled();
  fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Updated publication" } });
  fireEvent.click(screen.getByRole("button", { name: "Confirm" }));
  await waitFor(() => expect(passportsApi.replace).toHaveBeenCalledWith(original.id, "Updated publication"));
});
it("ignores a completed replacement after the session changed", async () => {
  let finish!: (p: Passport) => void;
  vi.mocked(passportsApi.replace).mockImplementation(
    () =>
      new Promise((r) => {
        finish = r;
      }),
  );
  const changed = vi.fn();
  mount("OWNER", changed);
  fireEvent.click(screen.getByRole("button", { name: "Issue replacement" }));
  fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Updated publication" } });
  fireEvent.click(screen.getByRole("button", { name: "Confirm" }));
  act(() => useAuthStore.getState().logout());
  await act(async () => finish({ ...original, versionNumber: 2 }));
  expect(changed).not.toHaveBeenCalled();
});
it("does not allow replacing an old version", () => {
  mount("OWNER", vi.fn(), { ...original, status: "SUPERSEDED", latestPublicCode: "ET-NEW" });
  expect(screen.queryByRole("button", { name: "Issue replacement" })).not.toBeInTheDocument();
});
it("shows issuance and revocation times with history links", () => {
  render(
    <PassportVersionLinks
      publicCode="ET-old"
      issuedAt="2026-12-01T00:00:00Z"
      revokedAt="2026-12-13T01:00:00Z"
      latestPublicCode="ET-new"
    />,
  );
  expect(screen.getAllByRole("time").map((node) => node.getAttribute("datetime"))).toEqual([
    "2026-12-01T00:00:00Z",
    "2026-12-13T01:00:00Z",
  ]);
  expect(screen.getByRole("link", { name: "View latest version" })).toHaveAttribute("href", "/verify/ET-new");
});
