import { StrictMode } from "react";
import { focusManager, QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { VerifyEmailPage } from "@/pages/auth/VerifyEmailPage";
import { ResetPasswordPage } from "@/pages/auth/ResetPasswordPage";
import { ForgotPasswordPage } from "@/pages/auth/ForgotPasswordPage";
import { EmailVerificationNotice } from "@/components/auth/EmailVerificationNotice";
import { authApi } from "@/api/auth";
import { ApiError } from "@/api/client";
import { useAuthStore } from "@/stores/authStore";
import { useContextStore } from "@/stores/contextStore";
import { sampleAuthResponse } from "@/test/fixtures/sample";
import i18n from "@/i18n";
let client: QueryClient;
beforeEach(async () => {
  await i18n.changeLanguage("en");
  window.history.replaceState(null, "", "/verify-email#token=secret-link");
  vi.spyOn(authApi, "verifyEmail").mockResolvedValue(undefined);
  vi.spyOn(authApi, "resetPassword").mockResolvedValue(undefined);
  vi.spyOn(authApi, "forgotPassword").mockResolvedValue(undefined);
  vi.spyOn(authApi, "verificationStatus").mockResolvedValue({ emailVerifiedAt: null });
  vi.spyOn(authApi, "resendVerification").mockResolvedValue(undefined);
});
afterEach(() => {
  cleanup();
  client?.clear();
  vi.restoreAllMocks();
  useAuthStore.getState().logout();
  window.history.replaceState(null, "", "/");
});
function mount(page: React.ReactNode) {
  client = new QueryClient({ defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false } } });
  render(
    <StrictMode>
      <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <QueryClientProvider client={client}>{page}</QueryClientProvider>
      </MemoryRouter>
    </StrictMode>,
  );
}
it("opening a verification link does not consume it, including StrictMode", async () => {
  mount(<VerifyEmailPage />);
  expect(authApi.verifyEmail).not.toHaveBeenCalled();
  expect(window.location.hash).toBe("");
  expect(screen.queryByText("secret-link")).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Verify email" }));
  await screen.findByText("Email verified.");
  expect(authApi.verifyEmail).toHaveBeenCalledOnce();
  expect(authApi.verifyEmail).toHaveBeenCalledWith("secret-link");
});
it("shows invalid-link guidance without exposing the token", async () => {
  vi.mocked(authApi.verifyEmail).mockRejectedValue(new ApiError(400, "ACCOUNT_TOKEN_INVALID", "invalid"));
  mount(<VerifyEmailPage />);
  fireEvent.click(screen.getByRole("button", { name: "Verify email" }));
  await screen.findByRole("alert");
  expect(screen.getByRole("link", { name: "Back to login" })).toBeVisible();
});
it("requires matching passwords and returns to login without creating a session", async () => {
  window.history.replaceState(null, "", "/reset-password#token=reset-secret");
  mount(<ResetPasswordPage />);
  fireEvent.change(screen.getByLabelText("New password"), { target: { value: "NewPassword123" } });
  fireEvent.change(screen.getByLabelText("Repeat password"), { target: { value: "Different123" } });
  fireEvent.click(screen.getByRole("button", { name: "Reset password" }));
  await screen.findByRole("alert");
  expect(authApi.resetPassword).not.toHaveBeenCalled();
  fireEvent.change(screen.getByLabelText("Repeat password"), { target: { value: "NewPassword123" } });
  fireEvent.click(screen.getByRole("button", { name: "Reset password" }));
  await screen.findByText("Password updated. Please log in again.");
  expect(useAuthStore.getState().accessToken).toBeNull();
  expect(authApi.resetPassword).toHaveBeenCalledWith("reset-secret", "NewPassword123");
});
it("shows a generic message after requesting a reset", async () => {
  mount(<ForgotPasswordPage />);
  fireEvent.change(screen.getByLabelText("Email"), { target: { value: "a@example.test" } });
  fireEvent.click(screen.getByRole("button", { name: "Send reset link" }));
  await screen.findByText(/If the account is active/);
});
it("keeps unverified accounts usable with a resend notice", async () => {
  useAuthStore.getState().setSession(sampleAuthResponse);
  mount(<EmailVerificationNotice />);
  await screen.findByRole("button", { name: "Resend verification email" });
  fireEvent.click(screen.getByRole("button", { name: "Resend verification email" }));
  await screen.findByText(/Please check your email/);
  expect(useAuthStore.getState().accessToken).not.toBeNull();
});
it("hides the notice after verification status refresh", async () => {
  useAuthStore.getState().setSession(sampleAuthResponse);
  mount(<EmailVerificationNotice />);
  await screen.findByRole("button", { name: "Resend verification email" });
  vi.mocked(authApi.verificationStatus).mockResolvedValue({ emailVerifiedAt: "2026-12-13T00:00:00Z" });
  await act(async () => {
    await client.invalidateQueries({ queryKey: ["email-verification"] });
  });
  await waitFor(() =>
    expect(screen.queryByRole("button", { name: "Resend verification email" })).not.toBeInTheDocument(),
  );
});
it("does not show resend success from the old session", async () => {
  let finish!: () => void;
  vi.mocked(authApi.resendVerification).mockImplementation(
    () =>
      new Promise((r) => {
        finish = r;
      }),
  );
  useAuthStore.getState().setSession(sampleAuthResponse);
  mount(<EmailVerificationNotice />);
  await screen.findByRole("button", { name: "Resend verification email" });
  fireEvent.click(screen.getByRole("button", { name: "Resend verification email" }));
  act(() => useAuthStore.getState().logout());
  await act(async () => finish());
  expect(screen.queryByText(/Please check your email/)).not.toBeInTheDocument();
});
it("allows resending again after the visible cooldown", async () => {
  useAuthStore.getState().setSession(sampleAuthResponse);
  mount(<EmailVerificationNotice />);
  await screen.findByRole("button", { name: "Resend verification email" });
  fireEvent.click(screen.getByRole("button", { name: "Resend verification email" }));
  await screen.findByText(/Please check your email/);
  expect(screen.getByRole("button", { name: /Resend verification email/ })).toBeDisabled();
});
it("refreshes verification when returning from another tab despite the app focus default", async () => {
  useAuthStore.getState().setSession(sampleAuthResponse);
  mount(<EmailVerificationNotice />);
  await screen.findByRole("button", { name: "Resend verification email" });
  vi.mocked(authApi.verificationStatus).mockResolvedValue({ emailVerifiedAt: "2026-12-13T00:00:00Z" });
  act(() => focusManager.setFocused(false));
  act(() => focusManager.setFocused(true));
  await waitFor(() =>
    expect(screen.queryByRole("button", { name: "Resend verification email" })).not.toBeInTheDocument(),
  );
  focusManager.setFocused(undefined);
});
it("refreshes verification after a token-free signal from another tab",async()=>{
  useAuthStore.getState().setSession(sampleAuthResponse);mount(<EmailVerificationNotice/>);
  await screen.findByRole("button",{name:"Resend verification email"});
  vi.mocked(authApi.verificationStatus).mockResolvedValue({emailVerifiedAt:"2026-12-13T00:00:00Z"});
  act(()=>window.dispatchEvent(new StorageEvent("storage",{key:"ecotrace-email-verified",newValue:"123"})));
  await waitFor(()=>expect(screen.queryByRole("button",{name:"Resend verification email"})).not.toBeInTheDocument());
});
it("does not log out a newer session after a delayed reset", async () => {
  let finish!: () => void;
  vi.mocked(authApi.resetPassword).mockImplementation(
    () =>
      new Promise((r) => {
        finish = r;
      }),
  );
  mount(<ResetPasswordPage />);
  fireEvent.change(screen.getByLabelText("New password"), { target: { value: "NewPassword123" } });
  fireEvent.change(screen.getByLabelText("Repeat password"), { target: { value: "NewPassword123" } });
  fireEvent.click(screen.getByRole("button", { name: "Reset password" }));
  act(() => useAuthStore.getState().setSession({ ...sampleAuthResponse, accessToken: "new-session" }));
  await act(async () => finish());
  expect(useAuthStore.getState().accessToken).toBe("new-session");
});
it("clears cached business data and context when resetting the same session", async () => {
  useAuthStore.getState().setSession(sampleAuthResponse);
  useContextStore.getState().setFacility("old-facility");
  useContextStore.getState().setPeriod("old-period");
  mount(<ResetPasswordPage />);
  client.setQueryData(["business-data"], "private");
  fireEvent.change(screen.getByLabelText("New password"), { target: { value: "NewPassword123" } });
  fireEvent.change(screen.getByLabelText("Repeat password"), { target: { value: "NewPassword123" } });
  fireEvent.click(screen.getByRole("button", { name: "Reset password" }));
  await screen.findByText("Password updated. Please log in again.");
  expect(useContextStore.getState().periodId).toBeNull();
  expect(client.getQueryData(["business-data"])).toBeUndefined();
});
it.each(["reset", "verify"] as const)("allows retry after a transient %s request failure", async (page) => {
  vi.mocked(authApi.resetPassword).mockRejectedValue(new ApiError(0, "NETWORK_ERROR", "offline"));
  vi.mocked(authApi.verifyEmail).mockRejectedValue(new ApiError(503, "UNAVAILABLE", "offline"));
  mount(page === "reset" ? <ResetPasswordPage /> : <VerifyEmailPage />);
  if (page === "reset") {
    fireEvent.change(screen.getByLabelText("New password"), { target: { value: "NewPassword123" } });
    fireEvent.change(screen.getByLabelText("Repeat password"), { target: { value: "NewPassword123" } });
  }
  fireEvent.click(screen.getByRole("button", { name: page === "reset" ? "Reset password" : "Verify email" }));
  await screen.findByText("The server could not complete the request. Please try again using this link.");
  expect(screen.queryByText(/This link is invalid or expired/)).not.toBeInTheDocument();
});
