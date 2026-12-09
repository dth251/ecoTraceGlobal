import { useId, useRef, useState, type FormEvent } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Input";
import { buildIndustryProfileRequest, IndustryProfileInputError, type IndustryProfileDraft } from "@/lib/industryProfile";
import { industrySessionKey, useIndustryProfile, useIndustrySession } from "@/queries/useIndustryProfile";
import type { Industry, IndustryProfile, NormMetric } from "@/types/domain";

interface Props { mode: "onboarding" | "settings"; onSaved?: (profile: IndustryProfile) => void }
type Data = ReturnType<typeof useIndustryProfile>;
function normText(profile: IndustryProfile, metric: NormMetric) {
  return profile.norms.find(n => n.metric === metric)?.value.toString().replace(/(\.\d*?)0+$/, "$1").replace(/\.$/, "") ?? "";
}
function toDraft(profile: IndustryProfile): IndustryProfileDraft {
  return {industry: profile.industry ?? "TEXTILE",
    electricity: normText(profile, "ELECTRICITY_KWH_PER_T"),
    materialLoss: normText(profile, "MATERIAL_LOSS_PCT")};
}

export function IndustryProfileForm(props: Props) {
  const session = useIndustrySession();
  return <SessionForm key={session} {...props}/>;
}

function SessionForm(props: Props) {
  const data = useIndustryProfile();
  const { t } = useTranslation();
  if (!data.session || data.profileQuery.isPending) return <p role="status">{t("industryProfile.loading")}</p>;
  if (!data.profileQuery.data) return <div>
    <p role="alert" className="text-danger">{t("industryProfile.loadError")}</p>
    <Button onClick={() => void data.profileQuery.refetch()}>{t("industryProfile.retry")}</Button>
  </div>;
  return <ProfileFields key={data.session} {...props} data={data} profile={data.profileQuery.data} />;
}

function ProfileFields({ mode, onSaved, data, profile }: Props & { data: Data; profile: IndustryProfile }) {
  const { t } = useTranslation();
  const industryId = useId();
  const [baseline, setBaseline] = useState(profile);
  const [draft, setDraft] = useState(() => toDraft(profile));
  const [edited, setEdited] = useState(false);
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState("");
  const [fieldError, setFieldError] = useState<"electricity" | "materialLoss" | null>(null);
  const saving = useRef(false);
  // Keep server refreshes from replacing user input. A new session remounts these fields.
  if (profile !== baseline && !edited) { setBaseline(profile); setDraft(toDraft(profile)); }
  const update = (field: keyof IndustryProfileDraft, value: string) => {
    setDraft(previous => ({...previous, [field]: value})); setEdited(true); setSaved(false); setFieldError(null); setError("");
  };
  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!data.canWrite || saving.current) return;
    setError(""); setFieldError(null); setSaved(false);
    let body;
    try { body = buildIndustryProfileRequest(draft, baseline); }
    catch (e) { if (e instanceof IndustryProfileInputError) setFieldError(e.field); return; }
    saving.current = true;
    const session = data.session;
    try {
      const result = await data.saveMutation.mutateAsync({body, session});
      if (industrySessionKey() !== session) return;
      setBaseline(result); setDraft(toDraft(result)); setEdited(false); setSaved(true);
      onSaved?.(result);
    } catch (e) {
      if (industrySessionKey() === session) setError(e && typeof e === "object" && "status" in e && e.status === 403 ? "forbidden" : "saveError");
    } finally { saving.current = false; }
  };
  const applied = data.normsQuery.data;
  const disabled = !data.canWrite || data.saveMutation.isPending;
  const hint = (metric: NormMetric) => {
    if (data.normsQuery.isFetching || data.normsQuery.isError) return null;
    if (!applied || applied.industry !== draft.industry) return null;
    const norm = applied.norms[metric];
    return norm ? <div className="mt-2 rounded-lg bg-slate-50 p-3 text-xs text-slate-600">
      <p className="font-semibold">{t("industryProfile.applied")}: {norm.origin === "ORGANIZATION" ? t("industryProfile.selfDeclared") : t("industryProfile.industryDefault")}</p>
      <p>{norm.origin === "ORGANIZATION" ? profile.norms.find(n => n.metric === metric)?.value ?? norm.typical : `${norm.min}–${norm.max}`} {norm.unit}</p>
      <p>{norm.source}</p>{norm.assumption && <span className="mt-1 inline-block rounded bg-amber-100 px-2 text-amber-800">{t("industryProfile.assumption")}</span>}
    </div> : <p className="mt-2 text-xs text-slate-500">{t("industryProfile.noDefault")}</p>;
  };
  return <form onSubmit={submit} noValidate className="max-w-2xl space-y-5">
    {data.profileQuery.isError && <div><p role="alert" className="text-sm text-amber-800">{t("industryProfile.refreshError")}</p><Button variant="secondary" onClick={() => void data.profileQuery.refetch()}>{t("industryProfile.retry")}</Button></div>}
    {!data.canWrite && <p className="rounded-lg bg-slate-50 p-3 text-sm text-slate-600">{t("industryProfile.readOnly")}</p>}
    <div><label htmlFor={industryId} className="mb-1.5 block text-sm font-semibold text-slate-700">{t("industryProfile.industry")}</label>
      <select id={industryId} value={draft.industry} disabled={disabled} onChange={e => update("industry", e.target.value as Industry)} className="w-full rounded-xl border border-slate-200 bg-white px-3.5 py-2.5 text-sm disabled:bg-slate-50">
        {(["TEXTILE", "STEEL", "FURNITURE", "OTHER"] as const).map(value => <option key={value} value={value}>{t(`industryProfile.industries.${value}`)}</option>)}
      </select>
      {draft.industry === "TEXTILE" && <p className="mt-2 text-xs text-slate-500">{t("industryProfile.textileHelp")}</p>}
    </div>
    <div className="border-t border-slate-100 pt-5"><h3 className="text-sm font-semibold">{t("industryProfile.optionalTitle")}</h3><p className="mt-1 text-sm text-slate-500">{t("industryProfile.optionalHelp")}</p></div>
    <div><Input label={t("industryProfile.electricity")} inputMode="decimal" value={draft.electricity} disabled={disabled} onChange={e => update("electricity", e.target.value)} error={fieldError === "electricity" ? t("industryProfile.electricityError") : undefined}/>{hint("ELECTRICITY_KWH_PER_T")}</div>
    <div><Input label={t("industryProfile.loss")} inputMode="decimal" value={draft.materialLoss} disabled={disabled} onChange={e => update("materialLoss", e.target.value)} error={fieldError === "materialLoss" ? t("industryProfile.lossError") : undefined}/>{hint("MATERIAL_LOSS_PCT")}</div>
    {edited && <p className="text-xs text-amber-800">{t("industryProfile.unsaved")}</p>}
    {!data.normsQuery.isError && applied?.industry !== draft.industry && <p className="text-xs text-slate-500">{t("industryProfile.saveForNorms")}</p>}
    {data.normsQuery.isError && <div><p className="text-sm text-slate-600">{t("industryProfile.normsError")}</p><Button variant="secondary" size="sm" onClick={() => void data.normsQuery.refetch()}>{t("industryProfile.retry")}</Button></div>}
    <p className="rounded-xl border border-emerald-100 bg-emerald-50 p-3 text-sm text-emerald-800">{t("industryProfile.massHelp")}</p>
    {mode === "settings" && <p className="text-xs text-slate-500">{t("industryProfile.resetHelp")}</p>}
    {error && <p role="alert" className="text-sm text-danger">{t(`industryProfile.${error}`)}</p>}
    {saved && <p role="status" className="text-sm text-emerald-700">{t("industryProfile.saved")}</p>}
    <div className="flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 pt-4">
      <p className="text-xs text-slate-500">{t(mode === "onboarding" ? "industryProfile.editLater" : "industryProfile.saveOnly")}</p>
      {data.canWrite ? <Button type="submit" loading={data.saveMutation.isPending}>{t(mode === "onboarding" ? "industryProfile.next" : "industryProfile.save")}</Button> : mode === "onboarding" && <Link className="text-sm underline" to="/dashboard">{t("industryProfile.dashboard")}</Link>}
    </div>
  </form>;
}
