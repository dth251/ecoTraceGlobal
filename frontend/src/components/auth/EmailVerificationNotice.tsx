import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { EMAIL_VERIFIED_SIGNAL } from "@/lib/accountTokenLink";
import { useQuery } from "@tanstack/react-query";
import { authApi } from "@/api/auth";
import { ApiError } from "@/api/client";
import { Button } from "@/components/ui/Button";
import { industrySessionKey, useIndustrySession } from "@/queries/useIndustryProfile";

export function EmailVerificationNotice() {
  const session = useIndustrySession();
  return session ? <Notice key={session} session={session} /> : null;
}
function Notice({ session }: { session: string }) {
  const { t } = useTranslation();
  const status = useQuery({
    queryKey: ["email-verification", session],
    queryFn: authApi.verificationStatus,
    retry: false,
    refetchOnWindowFocus: true,
  });
  const {refetch}=status;
  useEffect(()=>{
    const onVerified=(event:StorageEvent)=>{if(event.key===EMAIL_VERIFIED_SIGNAL)void refetch();};
    window.addEventListener("storage",onVerified);
    return()=>window.removeEventListener("storage",onVerified);
  },[refetch]);
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [until, setUntil] = useState(0);
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, []);
  const seconds = Math.max(0, Math.ceil((until - now) / 1000));
  async function resend() {
    if (busy || seconds) return;
    setBusy(true);
    setError(null);
    try {
      await authApi.resendVerification();
      if (session === industrySessionKey()) {
        setSent(true);
        setUntil(Date.now() + 60000);
        setNow(Date.now());
      }
    } catch (error) {
      if (session === industrySessionKey()) {
        const limited = error instanceof ApiError && error.status === 429;
        setError(limited ? "accountRecovery.rateLimited" : "accountRecovery.error");
        if (limited) {
          setUntil(Date.now() + 60000);
          setNow(Date.now());
        }
      }
    } finally {
      if (session === industrySessionKey()) setBusy(false);
    }
  }
  if (!status.data || status.data.emailVerifiedAt) return null;
  return (
    <aside className="flex flex-wrap items-center gap-3 bg-amber-50 px-6 py-3 text-sm">
      <p>{t("accountRecovery.unverified")}</p>
      {sent && <p role="status">{t("accountRecovery.checkMail")}</p>}
      <Button
        size="sm"
        variant="secondary"
        loading={busy}
        disabled={seconds > 0}
        onClick={() => void resend()}
      >
        {t("accountRecovery.resend")}
        {seconds > 0 ? ` (${seconds}s)` : ""}
      </Button>
      {error && <p role="alert">{t(error)}</p>}
    </aside>
  );
}
