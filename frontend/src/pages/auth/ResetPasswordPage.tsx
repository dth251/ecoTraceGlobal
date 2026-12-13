import { useQueryClient } from "@tanstack/react-query";
import { useContextStore } from "@/stores/contextStore";
import { ApiError } from "@/api/client";
import { useState, type FormEvent } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import { authApi } from "@/api/auth";
import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Input";
import { useAccountToken } from "@/lib/accountTokenLink";
import { useAuthStore } from "@/stores/authStore";

export function ResetPasswordPage() {
  const { t } = useTranslation();
  const client = useQueryClient();
  const token = useAccountToken();
  const [password, setPassword] = useState("");
  const [repeat, setRepeat] = useState("");
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const [error, setError] = useState<string | null>(null);
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (busy || !token) return;
    setError(null);
    if (password !== repeat) {
      setError("accountRecovery.mismatch");
      return;
    }
    if (
      password.length < 8 ||
      password.length > 72 ||
      !/[A-Za-z]/.test(password) ||
      !/[0-9]/.test(password)
    ) {
      setError("accountRecovery.passwordPolicy");
      return;
    }
    const origin = useAuthStore.getState().sessionVersion;
    setBusy(true);
    try {
      await authApi.resetPassword(token, password);
      setPassword("");
      setRepeat("");
      setDone(true);
      if (origin === useAuthStore.getState().sessionVersion) {
        useAuthStore.getState().logout();
        useContextStore.getState().reset();
        client.clear();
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
      <h1 className="text-2xl font-bold">{t("accountRecovery.reset")}</h1>
      {done ? (
        <p role="status">{t("accountRecovery.resetDone")}</p>
      ) : !token ? (
        <p role="alert">{t("accountRecovery.invalidLink")}</p>
      ) : (
        <form className="space-y-4" onSubmit={submit}>
          <Input
            label={t("accountRecovery.newPassword")}
            type="password"
            autoComplete="new-password"
            required
            maxLength={72}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
          <Input
            label={t("accountRecovery.repeatPassword")}
            type="password"
            autoComplete="new-password"
            required
            maxLength={72}
            value={repeat}
            onChange={(e) => setRepeat(e.target.value)}
          />
          <Button type="submit" loading={busy}>
            {t("accountRecovery.reset")}
          </Button>
        </form>
      )}
      {error && <p role="alert">{t(error)}</p>}
      <Link className="block underline" to="/login">
        {t("accountRecovery.backLogin")}
      </Link>
      <Link className="block underline" to="/forgot-password">
        {t("accountRecovery.sendReset")}
      </Link>
    </section>
  );
}
export default ResetPasswordPage;
