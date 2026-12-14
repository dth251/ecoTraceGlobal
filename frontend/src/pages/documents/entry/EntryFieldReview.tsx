import { useId, type ReactNode } from "react";
import { useTranslation } from "react-i18next";

export interface FieldReview {
  status: "approved" | "review" | "edited";
  reasons: string[];
}

export type ReviewFor = (field: string) => FieldReview | undefined;

const styles = {
  approved: "bg-emerald-100 text-emerald-900",
  review: "bg-amber-100 text-amber-900",
  edited: "bg-slate-100 text-slate-700",
};

export function EntryFieldReview({ review, children }: {
  review?: FieldReview;
  children: (props: { "aria-describedby"?: string }) => ReactNode;
}) {
  const id = useId();
  const { t } = useTranslation();
  if (!review) return children({});
  return <div data-entry-review={review.status} className="min-w-0 space-y-1">
    {children({ "aria-describedby": id })}
    <div id={id} className="flex flex-wrap items-baseline gap-x-2 gap-y-1 text-xs">
      <span className={`rounded-full px-2 py-0.5 font-semibold ${styles[review.status]}`}>
        {t(`entry.review.${review.status}`)}
      </span>
      {review.status === "review" && review.reasons.length > 0 && (
        <span className="text-slate-700">
          {[...new Set(review.reasons.map((reason) =>
            t(`entry.review.reason.${reason}`, { defaultValue: t("entry.review.reason.unknown") }),
          ))].join(" · ")}
        </span>
      )}
    </div>
  </div>;
}
