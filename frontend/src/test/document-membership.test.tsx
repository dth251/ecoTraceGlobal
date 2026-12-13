import { webcrypto } from "node:crypto";
import { useState } from "react";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { DocumentMembershipCard } from "@/pages/verify/DocumentMembershipCard";
import { passportsApi } from "@/api/passports";
import { ApiError } from "@/api/client";
import type { MerkleProof, PublicVerification } from "@/types/domain";
import i18n from "@/i18n";
vi.mock("@/api/passports", () => ({ passportsApi: { proof: vi.fn() } }));
const hash = "9894993e0f2673f98800107a5d32df95a9583b0b3ce64640a56bc8e5a66fd90a";
const root = "1adc116053e62d57f0394f3013cd0c8bf5357b654fa3842fe038027d2e6aacf9";
const merkle = { algorithm: "ET-MERKLE-SHA256-V1", root, leafCount: 1, scope: "REPORTING_PERIOD" as const };
const verification = { status: "VALID", signatureValid: true, merkle } as PublicVerification;
const proof: MerkleProof = {
  ...merkle,
  fileSha256: hash,
  leafIndex: 0,
  path: [],
  status: "VALID",
  signatureValid: true,
};
const lookup = vi.mocked(passportsApi.proof);
function choose(bytes = "invoice-A") {
  const file = new File([bytes], "invoice.pdf");
  Object.defineProperty(file, "arrayBuffer", { value: async () => new TextEncoder().encode(bytes).buffer });
  fireEvent.change(screen.getByLabelText(i18n.t("verify.membership.fileLabel")), {
    target: { files: [file] },
  });
}
beforeEach(async () => {
  vi.stubGlobal("crypto", webcrypto);
  lookup.mockReset();
  await i18n.changeLanguage("en");
});
it("identifies historical membership when the passport was superseded", async () => {
  lookup.mockResolvedValue({ ...proof, status: "SUPERSEDED" });
  render(<DocumentMembershipCard code="ET-old" verification={{ ...verification, status: "SUPERSEDED" }} />);
  choose();
  expect(
    await screen.findByText("The file belongs to this historical passport. A newer version exists."),
  ).toBeInTheDocument();
  expect(screen.queryByText(i18n.t("verify.membership.match"))).not.toBeInTheDocument();
});
function LifecycleHarness() {
  const [current, setCurrent] = useState(verification);
  return (
    <>
      <p>{current.status}</p>
      <DocumentMembershipCard
        code="ET-old"
        verification={current}
        onSuperseded={() => setCurrent({ ...current, status: "SUPERSEDED" })}
      />
    </>
  );
}
it("reconciles superseded status from a non-member response", async () => {
  lookup.mockRejectedValue(
    new ApiError(404, "DOCUMENT_NOT_IN_PASSPORT", "absent", { status: "SUPERSEDED", signatureValid: true }),
  );
  render(<LifecycleHarness />);
  choose();
  await screen.findByText("SUPERSEDED");
  expect(screen.getByText(i18n.t("verify.membership.absent"))).toBeVisible();
});
it("preserves the selected file and historical result after lifecycle-only refresh", async () => {
  lookup.mockResolvedValue({ ...proof, status: "SUPERSEDED" });
  render(<LifecycleHarness />);
  choose();
  await screen.findByText("SUPERSEDED");
  expect(
    await screen.findByText("The file belongs to this historical passport. A newer version exists."),
  ).toBeVisible();
  expect(screen.getByText("invoice.pdf")).toBeVisible();
});
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});
it("checks a local file and only sends its hash", async () => {
  lookup.mockResolvedValue(proof);
  render(<DocumentMembershipCard code="ET-test" verification={verification} />);
  choose();
  expect(await screen.findByText(i18n.t("verify.membership.match"))).toBeInTheDocument();
  expect(lookup).toHaveBeenCalledWith("ET-test", hash);
});
it("keeps revoked and invalid signatures distinct from membership success", async () => {
  lookup.mockResolvedValue({ ...proof, status: "REVOKED" });
  render(<DocumentMembershipCard code="ET-test" verification={verification} />);
  choose();
  expect(await screen.findByText(i18n.t("verify.membership.revoked"))).toBeInTheDocument();
  expect(screen.queryByText(i18n.t("verify.membership.match"))).not.toBeInTheDocument();
  cleanup();
  render(<DocumentMembershipCard code="ET-test" verification={{ ...verification, signatureValid: false }} />);
  expect(screen.getByText(i18n.t("verify.membership.invalid"))).toBeInTheDocument();
  expect(screen.queryByLabelText(i18n.t("verify.membership.fileLabel"))).not.toBeInTheDocument();
});
it("shows legacy fallback in both languages", async () => {
  const view = render(<DocumentMembershipCard code="old" verification={{ ...verification, merkle: null }} />);
  expect(screen.getByText(i18n.t("verify.membership.unavailable"))).toBeInTheDocument();
  await act(() => i18n.changeLanguage("vi"));
  view.rerender(<DocumentMembershipCard code="old" verification={{ ...verification, merkle: null }} />);
  expect(screen.getByText(i18n.t("verify.membership.unavailable"))).toBeInTheDocument();
  expect(lookup).not.toHaveBeenCalled();
});
it("distinguishes absence from integrity and network errors and supports retry", async () => {
  lookup
    .mockRejectedValueOnce({ code: "DOCUMENT_NOT_IN_PASSPORT" })
    .mockRejectedValueOnce({ code: "MERKLE_INTEGRITY_ERROR" })
    .mockRejectedValueOnce({ code: "NETWORK_ERROR" })
    .mockResolvedValueOnce(proof);
  render(<DocumentMembershipCard code="test" verification={verification} />);
  choose();
  expect(await screen.findByText(i18n.t("verify.membership.absent"))).toBeInTheDocument();
  choose();
  expect(await screen.findByText(i18n.t("verify.membership.integrity"))).toBeInTheDocument();
  choose();
  expect(await screen.findByText(i18n.t("verify.membership.error"))).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: i18n.t("verify.membership.retry") }));
  expect(await screen.findByText(i18n.t("verify.membership.match"))).toBeInTheDocument();
});
it("rejects tampered proof and ignores late results after file or route changes", async () => {
  let resolveOld!: (p: MerkleProof) => void;
  lookup
    .mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveOld = resolve;
        }),
    )
    .mockResolvedValue({ ...proof, root: "00".repeat(32) });
  const view = render(<DocumentMembershipCard code="old" verification={verification} />);
  choose();
  await waitFor(() => expect(lookup).toHaveBeenCalledTimes(1));
  choose("changed");
  expect(await screen.findByText(i18n.t("verify.membership.integrity"))).toBeInTheDocument();
  resolveOld(proof);
  await waitFor(() => expect(screen.queryByText(i18n.t("verify.membership.match"))).not.toBeInTheDocument());
  lookup.mockImplementationOnce(
    () =>
      new Promise((resolve) => {
        resolveOld = resolve;
      }),
  );
  choose();
  await waitFor(() => expect(lookup).toHaveBeenCalledTimes(3));
  view.rerender(<DocumentMembershipCard code="new" verification={verification} />);
  resolveOld(proof);
  await waitFor(() => expect(screen.queryByText(i18n.t("verify.membership.match"))).not.toBeInTheDocument());
});
