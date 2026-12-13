import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import { labels, sources } from "@/pages/dashboard/reconciliationEvidence";
import type { ExplanationGroup } from "@/types/domain";

export function ReconciliationExplanation({
  group,
  skippedNoWeight,
}: {
  group: ExplanationGroup;
  skippedNoWeight: unknown;
}) {
  const { t, i18n } = useTranslation();
  const en = i18n.language.startsWith("en");
  const label = (key: string) => t(`reconciliation.explanation.${key}`);
  return (
    <section aria-label={label("title")} className="mt-3 space-y-3 rounded-xl bg-slate-50 p-3 text-sm">
      {group.items.some((item) => item.source === "BACKEND") && (
        <p className="text-slate-600">{label("backend")}</p>
      )}
      {group.items.map((item) => {
        const next = en ? item.nextEn : item.nextVi;
        return (
          <div key={item.key} className="space-y-2">
            {item.source !== "BACKEND" && (
              <>
                <p className="font-medium text-slate-600">{label(sources[item.source])}</p>
                <p>{en ? item.textEn : item.textVi}</p>
                {next && (
                  <p>
                    <span className="font-medium">{label("next")}</span>
                    {" · "}
                    {next}
                  </p>
                )}
              </>
            )}
            {item.documents.length > 0 ? (
              <ul className="flex flex-wrap gap-x-4 gap-y-2">
                {item.documents.map((document, index) => (
                  <li key={document.id} className="min-w-0 max-w-full">
                    <span className="text-slate-600">
                      {label(labels[document.role])}
                      {" · "}
                    </span>
                    <Link
                      className="break-all text-brand-700 underline"
                      to={`/documents?documentId=${encodeURIComponent(document.id)}`}
                    >
                      {(typeof document.fileName === "string" && document.fileName) ||
                        t("reconciliation.document", { number: index + 1 })}
                    </Link>
                  </li>
                ))}
              </ul>
            ) : (
              group.status !== "SKIPPED" && <p className="text-slate-600">{label("noFile")}</p>
            )}
          </div>
        );
      })}
      {group.totalCases > group.items.length && (
        <p className="text-slate-600">
          {t("reconciliation.explanation.limited", { shown: group.items.length, total: group.totalCases })}
        </p>
      )}
      {group.code === "SHIPMENT_MATCH" &&
        typeof skippedNoWeight === "number" &&
        Number.isSafeInteger(skippedNoWeight) &&
        skippedNoWeight > 0 && (
          <p className="text-slate-600">
            {t("reconciliation.explanation.noWeight", { count: skippedNoWeight })}
          </p>
        )}
    </section>
  );
}
