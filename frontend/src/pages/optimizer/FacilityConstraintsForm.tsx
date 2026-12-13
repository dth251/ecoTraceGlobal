import { useState, type FormEvent } from "react";
import { useTranslation } from "react-i18next";
import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { facilitiesApi } from "@/api/facilities";
import { Button } from "@/components/ui/Button";
import { buildConstraintRequest, type ConstraintDraft } from "@/lib/optimizerConstraints";
import { industrySessionKey, useIndustrySession } from "@/queries/useIndustryProfile";
import { useOptimizerConstraints } from "@/queries/useOptimizerConstraints";
import { useAuthStore } from "@/stores/authStore";
import type { OptimizerConstraint } from "@/types/domain";

export function FacilityConstraintsForm() {
  const session = useIndustrySession();
  return session ? <SessionForm key={session} /> : null;
}
function SessionForm() {
  const { t } = useTranslation();
  const session = useIndustrySession();
  const facilities = useQuery({
    queryKey: ["facilities", session],
    queryFn: facilitiesApi.list,
    retry: false,
  });
  const [selected, setSelected] = useState<string | null>(null);
  const [dirty, setDirty] = useState(false);
  const facilityId = selected ?? facilities.data?.[0]?.id ?? null;
  const context = useOptimizerConstraints(facilityId);
  const role = useAuthStore((s) => s.user?.role);
  const canWrite = role === "OWNER" || role === "EDITOR";
  const blocked = facilities.isError || context.query.isError;
  const available = facilities.data?.some((f) => f.id === facilityId);
  return (
    <section className="card-surface space-y-4 p-5">
      <h2 className="text-lg font-bold">{t("constraints.title")}</h2>
      {facilities.isError && facilities.data && (
        <p role="alert">
          {t("reconciliation.error")}{" "}
          <Button onClick={() => void facilities.refetch()}>{t("reconciliation.retry")}</Button>
        </p>
      )}
      {context.query.isError && context.query.data && (
        <p role="alert">
          {t("reconciliation.error")}{" "}
          <Button onClick={() => void context.query.refetch()}>{t("reconciliation.retry")}</Button>
        </p>
      )}
      {facilities.isPending ? (
        <p>{t("reconciliation.loading")}</p>
      ) : facilities.isError && !facilities.data ? (
        <p role="alert">
          {t("reconciliation.error")}{" "}
          <Button onClick={() => void facilities.refetch()}>{t("reconciliation.retry")}</Button>
        </p>
      ) : !facilities.data.length ? (
        <Link className="underline" to="/settings">
          {t("constraints.addFacility")}
        </Link>
      ) : (
        <>
          <label className="block space-y-1">
            {t("constraints.facility")}
            <select
              className="block w-full rounded-xl border p-2"
              value={facilityId ?? ""}
              disabled={context.save.isPending}
              onChange={(e) => {
                if (!dirty || window.confirm(t("constraints.discard"))) {
                  setSelected(e.target.value);
                  setDirty(false);
                  context.save.reset();
                }
              }}
            >
              {facilities.data.map((f) => (
                <option value={f.id} key={f.id}>
                  {f.name}
                </option>
              ))}
            </select>
          </label>
          {!available ? (
            <p role="alert">{t("reconciliation.notFound")}</p>
          ) : context.query.isError && !context.query.data ? (
            <p role="alert">
              {t("reconciliation.error")}{" "}
              <Button onClick={() => void context.query.refetch()}>{t("reconciliation.retry")}</Button>
            </p>
          ) : context.query.data ? (
            <Editor
              key={facilityId}
              initial={context.query.data}
              context={context}
              canWrite={canWrite}
              blocked={blocked}
              onDirty={setDirty}
            />
          ) : (
            <p>{t("reconciliation.loading")}</p>
          )}
        </>
      )}
      <p className="text-sm text-slate-600">{t("constraints.scope")}</p>
    </section>
  );
}
function toDraft(value: OptimizerConstraint): ConstraintDraft {
  return {
    roofAreaM2: value.roofAreaM2 ?? "",
    budgetVnd: value.budgetVnd ?? "",
    targetReductionPct: value.targetReductionPct ?? "",
    targetYear: value.targetYear?.toString() ?? "",
    note: value.note ?? "",
  };
}
function Editor({
  initial,
  context,
  canWrite,
  blocked,
  onDirty,
}: {
  initial: OptimizerConstraint;
  context: ReturnType<typeof useOptimizerConstraints>;
  canWrite: boolean;
  blocked: boolean;
  onDirty: (dirty: boolean) => void;
}) {
  const { t } = useTranslation();
  const [source, setSource] = useState(initial);
  const [draft, setDraft] = useState(() => toDraft(initial));
  const [baseline, setBaseline] = useState(() => toDraft(initial));
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);
  if (source !== initial) {
    setSource(initial);
    if (JSON.stringify(draft) === JSON.stringify(baseline)) {
      const next = toDraft(initial);
      if (JSON.stringify(next) !== JSON.stringify(baseline)) setSaved(false);
      setDraft(next);
      setBaseline(next);
    }
  }
  const pending = context.save.isPending;
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    if (!canWrite || pending || blocked) return;
    setError(null);
    setSaved(false);
    const origin = context.session;
    try {
      const body = buildConstraintRequest(draft);
      const result = await context.save.mutateAsync({ id: initial.facilityId, origin, body });
      if (origin !== industrySessionKey()) return;
      const next = toDraft(result);
      setDraft(next);
      setBaseline(next);
      onDirty(false);
      setSaved(true);
    } catch (err) {
      if (origin === industrySessionKey())
        setError(
          err instanceof Error && err.message.startsWith("constraints.")
            ? err.message
            : "constraints.saveError",
        );
    }
  };
  return (
    <form onSubmit={submit} className="space-y-4">
      <div className="grid gap-3 sm:grid-cols-2">
        {(["roofAreaM2", "budgetVnd", "targetReductionPct", "targetYear", "note"] as const).map((field) => (
          <label className="block space-y-1" key={field}>
            {t(`constraints.${field}`)}
            <input
              type="text"
              inputMode={field === "note" ? "text" : field === "targetYear" ? "numeric" : "decimal"}
              className="block w-full rounded-xl border p-2 disabled:bg-slate-100"
              value={draft[field]}
              disabled={!canWrite || pending || blocked}
              maxLength={field === "note" ? 1000 : undefined}
              onChange={(e) => {
                const next = { ...draft, [field]: e.target.value };
                setDraft(next);
                onDirty(JSON.stringify(next) !== JSON.stringify(baseline));
                setSaved(false);
              }}
            />
          </label>
        ))}
      </div>
      <p className="text-xs text-slate-600">{t("constraints.format")}</p>
      {error && (
        <p role="alert" className="text-red-700">
          {t(error)}
        </p>
      )}
      {saved && (
        <p role="status" className="text-emerald-700">
          {t("constraints.saved")}
        </p>
      )}
      {canWrite && (
        <Button type="submit" loading={pending} disabled={blocked}>
          {t("constraints.save")}
        </Button>
      )}
    </form>
  );
}
