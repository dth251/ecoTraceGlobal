import { useState, type FormEvent } from "react";
import { useTranslation } from "react-i18next";
import { useQueryClient } from "@tanstack/react-query";
import { passportsApi } from "@/api/passports";
import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Input";
import { industrySessionKey, useIndustrySession } from "@/queries/useIndustryProfile";
import { useAuthStore } from "@/stores/authStore";
import type { Passport } from "@/types/domain";

export function PassportLifecycleActions({
  passport,
  onChanged,
}: {
  passport: Passport;
  onChanged: (passport: Passport | null) => void;
}) {
  const session = useIndustrySession();
  const role = useAuthStore((s) => s.user?.role);
  return session && role === "OWNER" ? (
    <Actions key={`${session}:${passport.id}`} passport={passport} onChanged={onChanged} />
  ) : null;
}
function Actions({
  passport,
  onChanged,
}: {
  passport: Passport;
  onChanged: (passport: Passport | null) => void;
}) {
  const { t } = useTranslation();
  const session = useIndustrySession();
  const client = useQueryClient();
  const [mode, setMode] = useState<"replace" | "revoke" | null>(null);
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(false);
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!mode || !reason.trim() || busy) return;
    setBusy(true);
    setError(false);
    try {
      const updated =
        mode === "replace"
          ? await passportsApi.replace(passport.id, reason.trim())
          : (await passportsApi.revoke(passport.id, reason.trim()), null);
      if (session !== industrySessionKey()) return;
      await Promise.all(
        ["passports", "passport-readiness", "verify", "passport-proof"].map((key) =>
          client.invalidateQueries({ queryKey: [key] }),
        ),
      );
      if (session === industrySessionKey()) onChanged(updated);
    } catch {
      if (session === industrySessionKey()) setError(true);
    } finally {
      if (session === industrySessionKey()) setBusy(false);
    }
  }
  return (
    <section className="space-y-3 border-t pt-3">
      {!mode ? (
        <div className="flex flex-wrap gap-2">
          {(passport.latestPublicCode ?? passport.publicCode) === passport.publicCode && (
            <Button size="sm" onClick={() => setMode("replace")}>
              {t("passportVersions.replace")}
            </Button>
          )}
          {passport.status !== "REVOKED" && (
            <Button size="sm" variant="danger" onClick={() => setMode("revoke")}>
              {t("passportVersions.revoke")}
            </Button>
          )}
        </div>
      ) : (
        <form onSubmit={submit} className="space-y-3">
          <p>{t(mode === "replace" ? "passportVersions.replacePrompt" : "passportVersions.revokePrompt")}</p>
          <Input
            label={t("passportVersions.reason")}
            required
            maxLength={1000}
            value={reason}
            disabled={busy}
            onChange={(e) => setReason(e.target.value)}
          />
          <div className="flex gap-2">
            <Button type="submit" loading={busy} disabled={!reason.trim()}>
              {t("passportVersions.confirm")}
            </Button>
            <Button
              variant="secondary"
              disabled={busy}
              onClick={() => {
                setMode(null);
                setReason("");
                setError(false);
              }}
            >
              {t("common.cancel")}
            </Button>
          </div>
        </form>
      )}
      {error && (
        <p role="alert" className="text-red-700">
          {t("passportVersions.error")}
        </p>
      )}
    </section>
  );
}
