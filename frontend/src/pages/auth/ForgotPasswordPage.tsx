import { useState, type FormEvent } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import { authApi } from "@/api/auth";
import { ApiError } from "@/api/client";
import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Input";

export function ForgotPasswordPage() {
  const { t } = useTranslation();
  const [email, setEmail] = useState("");
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState(false);
  const [error, setError] = useState<string | null>(null);
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (busy) return;
    setBusy(true);
    setError(null);
    try {
      await authApi.forgotPassword(email);
      setSent(true);
    } catch (e) {
      setError(
        e instanceof ApiError && e.status === 429 ? "accountRecovery.rateLimited" : "accountRecovery.error",
      );
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="card-surface space-y-4 p-6">
      <h1 className="text-2xl font-bold">{t("accountRecovery.forgot")}</h1>
      {sent ? (
        <p role="status">{t("accountRecovery.generic")}</p>
      ) : (
        <form onSubmit={submit} className="space-y-4">
          <Input
            label={t("auth.email")}
            type="email"
            required
            autoComplete="email"
            value={email}
            maxLength={255}
            onChange={(e) => setEmail(e.target.value)}
          />
          <Button type="submit" loading={busy}>
            {t("accountRecovery.sendReset")}
          </Button>
        </form>
      )}
      {error && <p role="alert">{t(error)}</p>}
      <Link className="block underline" to="/login">
        {t("accountRecovery.backLogin")}
      </Link>
    </section>
  );
}
export default ForgotPasswordPage;
