import { api, json } from "@/api/client";
import type { Organization, Role, User, IndustryProfile, UpdateIndustryProfileRequest, EffectiveNorms } from "@/types/domain";

export interface InviteUserRequest {
  email: string;
  fullName: string;
  role: Role;
}

export const organizationApi = {
  industryProfile: () => api<IndustryProfile>("/organizations/me/industry-profile"),
  updateIndustryProfile: (body: UpdateIndustryProfileRequest) =>
    api<IndustryProfile>("/organizations/me/industry-profile", { method: "PUT", ...json(body) }),
  effectiveNorms: () => api<EffectiveNorms>("/reconciliation/norms"),
  me: () => api<Organization>("/organizations/me"),
  update: (body: Partial<Pick<Organization, "name" | "taxCode" | "country">>) =>
    api<Organization>("/organizations/me", { method: "PUT", ...json(body) }),
  // TODO Sprint 6: quản lý người dùng
  listUsers: () => api<User[]>("/users"),
  inviteUser: (body: InviteUserRequest) => api<User>("/users", { method: "POST", ...json(body) }),
};
