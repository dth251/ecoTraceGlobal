import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { organizationApi } from "@/api/organization";
import { Button } from "@/components/ui/Button";
import { useReconciliation } from "@/queries/useReconciliation";
import { useIndustrySession } from "@/queries/useIndustryProfile";
import { keys } from "@/queries/keys";

const colors = {
  PASSED: "text-emerald-700",
  WARNING: "text-amber-700",
  FAILED: "text-red-700",
  SKIPPED: "text-slate-600",
};
export function ReconciliationCard({ periodId }: { periodId: string }) {
  const { t, i18n } = useTranslation();
  const session = useIndustrySession();
  const query = useReconciliation(periodId);
  const norms = useQuery({
    queryKey: keys.effectiveNorms(session),
    queryFn: organizationApi.effectiveNorms,
    enabled: !!session,
    retry: false,
  });
  const report = query.data;
  if (!session) return null;
  return (
    <section className="card-surface space-y-4 p-5" aria-labelledby="reconciliation-title">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 id="reconciliation-title" className="text-lg font-bold">
          {t("reconciliation.title")}
        </h2>
        <Button variant="secondary" loading={query.isFetching} onClick={() => void query.refetch()}>
          {t("reconciliation.retry")}
        </Button>
      </div>
      {query.isPending && <p role="status">{t("reconciliation.loading")}</p>}
      {query.isError && (
        <p role="alert" className="text-red-700">
          {t(report ? "reconciliation.stale" : "reconciliation.error")}
        </p>
      )}
      {report && (
        <>
          <p className={`font-semibold ${colors[report.status] ?? colors.SKIPPED}`}>
            {t(`reconciliation.status.${report.status}`, report.status)}
          </p>
          <p>{t("reconciliation.counts", { ...report })}</p>
          {report.skipped > 0 && <p className="text-amber-700">{t("reconciliation.incomplete")}</p>}
          <p className="text-sm text-slate-600">
            {t("reconciliation.checkedAt")}{" "}
            <time dateTime={report.checkedAt}>
              {new Date(report.checkedAt).toLocaleString(i18n.language)}
            </time>
          </p>
          <div className="divide-y divide-slate-200">
            {report.checks.map((check, index) => (
              <details key={`${check.code}-${index}`} className="py-3">
                <summary className="cursor-pointer font-medium">
                  <span className={colors[check.status] ?? colors.SKIPPED}>
                    {t(`reconciliation.status.${check.status}`, check.status)}
                  </span>{" "}
                  · {i18n.language.startsWith("en") ? check.messageEn : check.message}
                </summary>
                <div className="mt-3 space-y-2 text-sm">
                  {check.actual != null && (
                    <p>
                      {t("reconciliation.actual")}:{" "}
                      <span>
                        {check.actual} {check.unit}
                      </span>
                    </p>
                  )}
                  {check.expected != null && (
                    <p>
                      {t("reconciliation.expected")}: {check.expected} {check.unit}
                    </p>
                  )}
                  <div className="flex flex-wrap gap-3">
                    {check.documentIds.map((id, i) => (
                      <Link
                        className="text-brand-700 underline"
                        key={id}
                        to={`/documents?documentId=${encodeURIComponent(id)}`}
                      >
                        {t("reconciliation.document", { number: i + 1 })}
                      </Link>
                    ))}
                    {check.activityIds.map((id, i) => (
                      <Link
                        className="text-brand-700 underline"
                        key={id}
                        to={`/activities?activityId=${encodeURIComponent(id)}`}
                      >
                        {t("reconciliation.activity", { number: i + 1 })}
                      </Link>
                    ))}
                  </div>
                </div>
              </details>
            ))}
          </div>
          {norms.data &&
            Object.entries(norms.data.norms).map(
              ([metric, norm]) =>
                norm && (
                  <p className="text-xs text-slate-600" key={metric}>
                    {t(
                      metric === "ELECTRICITY_KWH_PER_T"
                        ? "industryProfile.electricity"
                        : "industryProfile.loss",
                    )}
                    : {norm.min}–{norm.max} {norm.unit} · {norm.source}
                    {norm.assumption ? ` · ${t("reconciliation.assumption")}` : ""}
                  </p>
                ),
            )}
        </>
      )}
    </section>
  );
}
