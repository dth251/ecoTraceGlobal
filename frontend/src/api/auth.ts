import { api, json } from "@/api/client";
import type { AuthResponse, LoginRequest, RegisterRequest } from "@/types/domain";

export const authApi = {
  forgotPassword: (email: string) =>
    api<void>("/auth/forgot-password", { method: "POST", ...json({ email }) }, false),
  resetPassword: (token: string, password: string) =>
    api<void>("/auth/reset-password", { method: "POST", ...json({ token, password }) }, false),
  verifyEmail: (token: string) =>
    api<void>("/auth/verify-email", { method: "POST", ...json({ token }) }, false),
  resendVerification: () => api<void>("/auth/resend-verification", { method: "POST" }),
  verificationStatus: () => api<{ emailVerifiedAt: string | null }>("/auth/email-verification"),
  login: (body: LoginRequest) => api<AuthResponse>("/auth/login", { method: "POST", ...json(body) }, false),
  register: (body: RegisterRequest) =>
    api<AuthResponse>("/auth/register", { method: "POST", ...json(body) }, false),
  refresh: (refreshToken: string) =>
    api<AuthResponse>("/auth/refresh", { method: "POST", ...json({ refreshToken }) }, false),
};
