import type { PassportReadiness } from "@/api/ai";
import { api, json, qs } from "@/api/client";
import type { MerkleProof, Passport, PublicVerification } from "@/types/domain";

// TODO Sprint 5: hộ chiếu xanh
export const passportsApi = {
  list: (periodId: string) => api<Passport[]>(`/periods/${periodId}/passports`),
  /** Xét trước điều kiện cấp cho sản phẩm: quyết định, điểm, điều kiện chưa đạt và việc cần làm. */
  readiness: (periodId: string, productId: string, language = "vi") =>
    api<PassportReadiness>(`/periods/${periodId}/passports/readiness${qs({ productId, language })}`),
  issue: (periodId: string, productId: string) =>
    api<Passport>(`/periods/${periodId}/passports`, { method: "POST", ...json({ productId }) }),
  replace: (id: string, reason: string) =>
    api<Passport>(`/passports/${id}/replace`, { method: "POST", ...json({ reason }) }),
  revoke: (id: string, reason: string) =>
    api<void>(`/passports/${id}/revoke`, { method: "POST", ...json({ reason }) }),
  /** Công khai, không cần token, không thử refresh */
  verify: (code: string) => api<PublicVerification>(`/public/verify/${encodeURIComponent(code)}`, {}, false),
  proof: (code: string, sha256: string) =>
    api<MerkleProof>(`/public/verify/${encodeURIComponent(code)}/proof${qs({ sha256 })}`, {}, false),
};
