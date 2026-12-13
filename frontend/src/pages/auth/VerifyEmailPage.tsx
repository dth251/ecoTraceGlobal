import { ApiError } from "@/api/client";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useQueryClient } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { authApi } from "@/api/auth";
import { Button } from "@/components/ui/Button";
import { EMAIL_VERIFIED_SIGNAL, useAccountToken } from "@/lib/accountTokenLink";

export function VerifyEmailPage() {
  const { t } = useTranslation();
  const token = useAccountToken();
  const client = useQueryClient();
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const [error, setError] = useState<string | null>(null);
  async function verify() {
    if (!token || busy) return;
    setBusy(true);
    setError(null);
    try {
      await authApi.verifyEmail(token);
      setDone(true);
      void client.invalidateQueries({ queryKey: ["email-verification"] });
      try {
        // Signal only an event timestamp; never store the link, token or email address.
        localStorage.setItem(EMAIL_VERIFIED_SIGNAL, String(Date.now()));
      } catch {
        // Focus refetch remains available when browser storage is disabled.
      }
    } catch (error) {
      setError(
        error instanceof ApiError && error.code === "ACCOUNT_TOKEN_INVALID"
          ? "accountRecovery.invalidLink"
          : "accountRecovery.transient",
      );
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="card-surface space-y-4 p-6">
      <h1 className="text-2xl font-bold">{t("accountRecovery.verifyTitle")}</h1>
      {done ? (
        <p role="status">{t("accountRecovery.verified")}</p>
      ) : !token ? (
        <p role="alert">{t("accountRecovery.invalidLink")}</p>
      ) : (
        <>
          <p>{t("accountRecovery.verifyPrompt")}</p>
          <Button loading={busy} onClick={() => void verify()}>
            {t("accountRecovery.verify")}
          </Button>
        </>
      )}
      {error && <p role="alert">{t(error)}</p>}
      <Link className="block underline" to="/login">
        {t("accountRecovery.backLogin")}
      </Link>
    </section>
  );
}
export default VerifyEmailPage;
