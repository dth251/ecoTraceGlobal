import { api, json } from "@/api/client";
import type { Organization, Role, User, IndustryProfile, UpdateIndustryProfileRequest, EffectiveNorms } from "@/types/domain";

export interface InviteUserRequest {
  email: string;
  fullName: string;
  role: Role;
}

// Preserve decimal tokens before JSON.parse can round an existing NUMERIC(18,6).
// Matching complete quoted strings first leaves notes, escaped quotes and keys untouched.
function parseIndustryProfile(text: string): IndustryProfile {
  return JSON.parse(text.replace(/"(?:\\.|[^"\\])*"|-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?/g,
    token => token.startsWith('"') ? token : JSON.stringify(token))) as IndustryProfile;
}

export const organizationApi = {
  industryProfile: () => api<IndustryProfile>("/organizations/me/industry-profile", {}, true, parseIndustryProfile),
  updateIndustryProfile: (body: UpdateIndustryProfileRequest) =>
    api<IndustryProfile>("/organizations/me/industry-profile", { method: "PUT", ...json(body) }, true, parseIndustryProfile),
  effectiveNorms: () => api<EffectiveNorms>("/reconciliation/norms"),
  me: () => api<Organization>("/organizations/me"),
  update: (body: Partial<Pick<Organization, "name" | "taxCode" | "country">>) =>
    api<Organization>("/organizations/me", { method: "PUT", ...json(body) }),
  // TODO Sprint 6: quản lý người dùng
  listUsers: () => api<User[]>("/users"),
  inviteUser: (body: InviteUserRequest) => api<User>("/users", { method: "POST", ...json(body) }),
};
