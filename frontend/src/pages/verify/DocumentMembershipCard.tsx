import { useEffect, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { passportsApi } from "@/api/passports";
import { Button } from "@/components/ui/Button";
import { hashFile, verifyMerkleProof } from "@/lib/merkle";
import type { PublicVerification } from "@/types/domain";

type Result =
  | "checking"
  | "match"
  | "superseded"
  | "absent"
  | "integrity"
  | "revoked"
  | "error"
  | "tooLarge"
  | "cryptoUnavailable"
  | "unavailable";
export function DocumentMembershipCard({
  code,
  verification,
  onRevoked,
  onSuperseded,
}: {
  code: string;
  verification: PublicVerification;
  onRevoked?: () => void;
  onSuperseded?: () => void;
}) {
  const { t } = useTranslation();
  const generation = useRef(0);
  const [file, setFile] = useState<File | null>(null);
  const [result, setResult] = useState<Result | null>(null);
  const [hash, setHash] = useState("");
  const [revoked, setRevoked] = useState(verification.status === "REVOKED");
  const metadata = verification.merkle;
  useEffect(() => {
    const invalidate = () => {
      generation.current++;
    };
    invalidate();
    setFile(null);
    setResult(null);
    setHash("");
    return invalidate;
  }, [
    code,
    metadata?.root,
    metadata?.leafCount,
    metadata?.algorithm,
    metadata?.scope,
    verification.signatureValid,
  ]);

  useEffect(() => {
    setRevoked(verification.status === "REVOKED");
    if (verification.status === "REVOKED")
      setResult((previous) => (previous === "match" || previous === "superseded" ? "revoked" : previous));
  }, [code, verification.status]);

  async function check(selected: File) {
    const request = ++generation.current;
    setFile(selected);
    setHash("");
    setResult("checking");
    const current = () => request === generation.current;
    try {
      if (!metadata || !verification.signatureValid) return;
      const fileHash = await hashFile(selected);
      if (!current()) return;
      setHash(fileHash);
      const proof = await passportsApi.proof(code, fileHash);
      if (!current()) return;
      const valid = await verifyMerkleProof(fileHash, proof, metadata);
      if (!current()) return;
      if (valid && proof.status === "REVOKED") {
        setRevoked(true);
        onRevoked?.();
      }
      if (valid && proof.status === "SUPERSEDED") onSuperseded?.();
      setResult(
        !valid
          ? "integrity"
          : revoked || verification.status === "REVOKED" || proof.status === "REVOKED"
            ? "revoked"
            : verification.status === "SUPERSEDED" || proof.status === "SUPERSEDED"
              ? "superseded"
              : "match",
      );
    } catch (error) {
      if (!current()) return;
      const code =
        error && typeof error === "object" && "code" in error
          ? error.code
          : error instanceof Error
            ? error.message
            : "";
      const details = error && typeof error === "object" && "details" in error ? error.details : null;
      if (
        code === "DOCUMENT_NOT_IN_PASSPORT" &&
        details &&
        typeof details === "object" &&
        "status" in details &&
        "signatureValid" in details &&
        details.signatureValid === true
      ) {
        if (details.status === "REVOKED") {
          setRevoked(true);
          onRevoked?.();
        }
        if (details.status === "SUPERSEDED") onSuperseded?.();
      }
      setResult(
        code === "DOCUMENT_NOT_IN_PASSPORT"
          ? "absent"
          : code === "MERKLE_INTEGRITY_ERROR"
            ? "integrity"
            : code === "MERKLE_UNAVAILABLE"
              ? "unavailable"
              : code === "FILE_TOO_LARGE"
                ? "tooLarge"
                : code === "CRYPTO_UNAVAILABLE"
                  ? "cryptoUnavailable"
                  : "error",
      );
    }
  }
  return (
    <section className="space-y-3 border-t border-slate-200 pt-4" aria-labelledby="membership-title">
      <h2 id="membership-title" className="text-sm font-bold text-slate-900">
        {t("verify.membership.title")}
      </h2>
      {!verification.signatureValid ? (
        <p role="alert" className="text-sm text-danger">
          {t("verify.membership.invalid")}
        </p>
      ) : !metadata ? (
        <p className="text-sm text-slate-600">{t("verify.membership.unavailable")}</p>
      ) : (
        <>
          <p className="text-xs text-slate-600">{t("verify.membership.description")}</p>
          {(revoked || verification.status === "REVOKED") && result !== "revoked" && (
            <p className="text-sm text-danger">{t("verify.membership.revoked")}</p>
          )}
          <label className="block text-xs font-medium" htmlFor="membership-file">
            {t("verify.membership.fileLabel")}
          </label>
          <input
            key={code}
            id="membership-file"
            type="file"
            className="block w-full min-w-0 text-xs file:mr-2 file:rounded-md file:border file:border-slate-200 file:bg-white file:p-2"
            onChange={(event) => {
              const selected = event.target.files?.[0];
              if (selected) void check(selected);
              event.target.value = "";
            }}
          />
          {file && <p className="break-all text-xs text-slate-500">{file.name}</p>}
          {result && (
            <p
              role="status"
              aria-live="polite"
              className={`rounded-lg p-3 text-sm ${result === "match" ? "bg-emerald-50 text-emerald-800" : "bg-slate-50 text-slate-800"}`}
            >
              {t(
                result === "superseded"
                  ? "passportVersions.historicalMembership"
                  : `verify.membership.${result}`,
              )}
            </p>
          )}
          {result === "absent" && (
            <p className="text-xs text-slate-600">{t("verify.membership.exactBytes")}</p>
          )}
          {result === "error" && file && (
            <Button size="sm" variant="secondary" onClick={() => void check(file)}>
              {t("verify.membership.retry")}
            </Button>
          )}
          {hash && (
            <details className="text-xs text-slate-500">
              <summary className="cursor-pointer">{t("verify.membership.details")}</summary>
              <dl className="mt-2 space-y-1">
                <dt>SHA-256</dt>
                <dd className="break-all font-mono">{hash}</dd>
                <dt>Merkle root</dt>
                <dd className="break-all font-mono">{metadata.root}</dd>
              </dl>
            </details>
          )}
          <p className="text-xs text-slate-500">{t("verify.membership.scope")}</p>
        </>
      )}
    </section>
  );
}
