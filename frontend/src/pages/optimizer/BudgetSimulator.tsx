import { useId, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { optimizerApi } from "@/api/optimizer";
import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Input";
import type { useCurrentContext } from "@/hooks/useCurrentContext";
import { formatNumber } from "@/lib/format";
import { keys } from "@/queries/keys";
import { useAuthStore } from "@/stores/authStore";
import type { Facility, Period } from "@/types/domain";
import type { OptimizerConstraints, PlanBasis, PlanMode, PlanRequest, PlanResponse } from "@/types/planner";
import { BUDGET_LIMIT, budgetScales, budgetText, fullMonths, parseBudget, parseEquipment, parseReductionTarget, rangeBudget, scaleFor } from "./budgetInput";
import { useBudgetPlan } from "./useBudgetPlan";
import { PlanExplanationPanel } from "./PlanExplanationPanel";
import { PlanMaccChart } from "./PlanMaccChart";

const prefix = "optimizer.budgetSimulator";
const equipment = {
  roofAreaM2: [1_000_000, 2],
  ledCount: [1_000_000, 0],
  motorCount: [10_000, 0],
  motorKwEach: [10_000, 1],
  oilBoilerTph: [1_000, 1],
} as const;
type EquipmentField = keyof typeof equipment;
const englishUnits: Record<string, string> = {
  LED_LIGHTING: "fixtures",
  VFD_MOTOR: "kW",
  BIOMASS_BOILER: "t/h",
};

export function BudgetSimulator({ context }: { context: ReturnType<typeof useCurrentContext> }) {
  const { t } = useTranslation();
  const user = useAuthStore((s) => s.user);
  const session = useAuthStore((s) => s.sessionVersion);
  const { facilityId, periodId, facility, period, isLoading } = context;
  if (user?.role !== "OWNER" && user?.role !== "EDITOR") return null;

  return (
    <section aria-label={t(`${prefix}.title`)} className="min-w-0 rounded-2xl border border-slate-200 bg-white p-4 sm:p-6">
      <h2 className="font-bold text-slate-900">{t(`${prefix}.title`)}</h2>
      {isLoading ? <p role="status">{t(`${prefix}.loading`)}</p>
        : !facility || !period || facility.id !== facilityId || period.id !== periodId || period.facilityId !== facility.id
          ? <p className="mt-2 text-sm text-slate-600">{t(`${prefix}.selectContext`)}</p>
          : <BudgetSetup key={`${session}:${user.id}:${facility.id}:${period.id}`}
              facility={facility} period={period} session={session} userId={user.id} />}
    </section>
  );
}

function BudgetSetup({ facility, period, session, userId }: {
  facility: Facility; period: Period; session: number; userId: string;
}) {
  const { t } = useTranslation();
  const constraints = useQuery({
    queryKey: keys.budgetConstraints(session, userId, facility.id),
    queryFn: ({ signal }) => optimizerApi.getConstraints(facility.id, signal),
    refetchOnMount: "always",
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    retry: false,
  });
  if (constraints.isError || (constraints.data && constraints.data.facilityId !== facility.id)) {
    return <div className="mt-3">
      <p role="alert">{t(`${prefix}.constraintsError`)}</p>
      <Button type="button" variant="secondary" onClick={() => void constraints.refetch()} loading={constraints.isFetching}>
        {t(`${prefix}.retry`)}
      </Button>
    </div>;
  }
  if (!constraints.data || (constraints.isFetching && !constraints.isFetchedAfterMount)) {
    return <p role="status">{t(`${prefix}.loading`)}</p>;
  }
  return <BudgetForm facility={facility} period={period} constraints={constraints.data} />;
}

function BudgetForm({ facility, period, constraints }: {
  facility: Facility; period: Period; constraints: OptimizerConstraints;
}) {
  const { t, i18n } = useTranslation();
  const msg = (name: string, options?: Record<string, unknown>) => t(`${prefix}.${name}`, options ?? {});
  const lang = i18n.resolvedLanguage ?? i18n.language;
  const id = useId();
  const months = fullMonths(period.startDate, period.endDate);
  const originalBasis = months === 12 ? "INVENTORY" : "EQUIPMENT_ONLY";
  const saved = constraints.budgetVnd;
  const validSaved = saved != null && Number.isSafeInteger(saved) && saved >= 0 && saved <= BUDGET_LIMIT;
  const initialBudget = validSaved ? budgetText(saved, lang) : saved != null ? String(saved) : "";
  const initialFields = {
    roofAreaM2: constraints.roofAreaM2 == null ? "" : String(constraints.roofAreaM2),
    ledCount: "0", motorCount: "0", motorKwEach: "0", oilBoilerTph: "0",
  };
  const [budget, setBudget] = useState(initialBudget);
  const [savedInvalid, setSavedInvalid] = useState(saved != null && !validSaved);
  const [scaleIndex, setScaleIndex] = useState(validSaved ? scaleFor(saved) : 0);
  const [fields, setFields] = useState(initialFields);
  const [basis, setBasis] = useState<PlanBasis>(originalBasis);
  const [mode, setMode] = useState<PlanMode>("MAX_REDUCTION");
  const [targetBasis, setTargetBasis] = useState<PlanBasis>(months === 12 ? "INVENTORY" : months ? "PROJECT_MONTHS" : "EQUIPMENT_ONLY");
  const [target, setTarget] = useState(() => String(constraints.targetReductionPct ?? ""));
  const [budgetCap, setBudgetCap] = useState("");
  const minimumCost = mode === "MIN_COST";
  const activeBasis = minimumCost ? targetBasis : basis;
  const limit = budgetScales[scaleIndex];
  const vnd = savedInvalid ? null : parseBudget(budget);
  const targetPct = parseReductionTarget(target);
  const cap = parseBudget(budgetCap);
  const capInvalid = budgetCap.trim() !== "" && cap === null;
  const modeValid = minimumCost ? activeBasis !== "EQUIPMENT_ONLY" && targetPct !== null && !capInvalid : vnd !== null;

  const roofAreaM2 = parseEquipment(fields.roofAreaM2, ...equipment.roofAreaM2);
  const ledCount = parseEquipment(fields.ledCount, ...equipment.ledCount);
  const motorCount = parseEquipment(fields.motorCount, ...equipment.motorCount);
  const motorKwEach = parseEquipment(fields.motorKwEach, ...equipment.motorKwEach);
  const oilBoilerTph = parseEquipment(fields.oilBoilerTph, ...equipment.oilBoilerTph);
  const roofValid = roofAreaM2 !== null || !fields.roofAreaM2.trim();
  const pairValid = motorCount !== null && motorKwEach !== null && (motorCount > 0) === (motorKwEach > 0);
  const roofAvailable = Math.min(roofAreaM2 ?? Infinity, constraints.roofAreaM2 ?? Infinity);
  const hasEquipment = (Number.isFinite(roofAvailable) && roofAvailable > 0)
    || (ledCount ?? 0) > 0 || (motorCount ?? 0) > 0 || (oilBoilerTph ?? 0) > 0;
  const request: PlanRequest | null = modeValid && roofValid && pairValid && (hasEquipment || minimumCost)
    && ledCount !== null && motorCount !== null && motorKwEach !== null && oilBoilerTph !== null
    ? { facilityId: facility.id, mode, basis: activeBasis, budgetVnd: (minimumCost ? cap : vnd) ?? undefined,
        targetReductionPct: minimumCost ? targetPct ?? undefined : undefined,
        roofAreaM2: roofAreaM2 ?? undefined, ledCount, motorCount, motorKwEach, oilBoilerTph }
    : null;
  const { state, retry } = useBudgetPlan(period.id, request);
  const money = (amount: number) => msg("amount", { value: formatNumber(amount, lang, 0) });
  const budgetError = savedInvalid || (budget.trim() !== "" && vnd === null);
  const responseError = state.kind === "error" ? state.error : null;
  const errorsByField = new Set<string>();
  if (responseError?.code === "VALIDATION_ERROR" && Array.isArray(responseError.details)) {
    for (const issue of responseError.details) {
      if (issue && typeof issue.field === "string") errorsByField.add(issue.field);
    }
  }
  const editBudget = (value: string) => {
    setSavedInvalid(false);
    setBudget(value);
    const parsed = parseBudget(value);
    if (parsed !== null) setScaleIndex((prev) => Math.max(prev, scaleFor(parsed)));
  };
  const reset = () => {
    setBudget(initialBudget);
    setSavedInvalid(saved != null && !validSaved);
    setScaleIndex(validSaved ? scaleFor(saved) : 0);
    setFields(initialFields);
    setBasis(originalBasis);
  };

  return <>
    <p className="mt-1 text-sm text-slate-600">{facility.name} · {period.name} · {msg("preview")}</p>
    <div className="mt-4 grid gap-5 lg:grid-cols-2">
      <div className="min-w-0 space-y-4">
        <div>
          <label className="block text-sm font-semibold" htmlFor={`${id}-mode`}>{msg("mode")}</label>
          <select id={`${id}-mode`} className="mt-1 w-full rounded-xl border border-slate-300 bg-white p-2 text-sm"
            value={mode} onChange={(e) => setMode(e.target.value as PlanMode)}>
            <option value="MAX_REDUCTION">{msg("maxReduction")}</option>
            <option value="MIN_COST">{msg("minCost")}</option>
          </select>
        </div>
        <div>
          <label className="block text-sm font-semibold" htmlFor={`${id}-basis`}>{msg("basis")}</label>
          <select id={`${id}-basis`} className="mt-1 w-full rounded-xl border border-slate-300 bg-white p-2 text-sm"
            value={activeBasis} onChange={(e) => (minimumCost ? setTargetBasis : setBasis)(e.target.value as PlanBasis)}>
            {months === 12 && <option value="INVENTORY">{msg("INVENTORY")}</option>}
            {months != null && months < 12 && <option value="PROJECT_MONTHS">{msg("PROJECT_MONTHS")}</option>}
            {(!minimumCost || months == null) && <option value="EQUIPMENT_ONLY">{msg("EQUIPMENT_ONLY")}</option>}
          </select>
          {activeBasis !== "INVENTORY" && <p className="mt-1 text-xs text-amber-800">
            {minimumCost && activeBasis === "EQUIPMENT_ONLY" ? msg("targetNeedsBaseline")
              : msg(`warning.${activeBasis === "PROJECT_MONTHS" ? "PROJECTED_BASELINE" : "EQUIPMENT_ONLY"}`, { months })}
          </p>}
        </div>
        {minimumCost ? <div className="space-y-3">
          <Input label={msg("targetInput")} inputMode="decimal" value={target}
            error={(target.trim() && targetPct === null) || errorsByField.has("targetReductionPct") ? msg("invalidTarget") : undefined}
            onChange={(e) => setTarget(e.target.value)} />
          <Input label={msg("optionalCap")} inputMode="decimal" value={budgetCap}
            error={capInvalid || errorsByField.has("budgetVnd") ? msg("invalidBudget") : undefined}
            onChange={(e) => setBudgetCap(e.target.value)} />
        </div> : <div className="space-y-2">
          <label className="block text-sm font-semibold" htmlFor={`${id}-budget`}>{msg("budget")}</label>
          <Input id={`${id}-budget`} inputMode="decimal" value={budget}
            aria-invalid={budgetError || errorsByField.has("budgetVnd")}
            aria-describedby={`${id}-budget-help${budgetError || errorsByField.has("budgetVnd") ? ` ${id}-budget-error` : ""}`}
            onChange={(e) => editBudget(e.target.value)}
            onBlur={() => { if (vnd !== null) setBudget(budgetText(vnd, lang)); }} />
          <p id={`${id}-budget-help`} className="text-xs text-slate-600">{msg("budgetHelp")}</p>
          {(budgetError || errorsByField.has("budgetVnd")) && <p id={`${id}-budget-error`} className="text-xs text-red-700">
            {msg("invalidBudget")}
          </p>}
          <label className="block text-sm font-semibold" htmlFor={`${id}-range`}>{msg("range")}</label>
          <input id={`${id}-range`} className="w-full cursor-pointer accent-emerald-700" type="range"
            min={0} max={limit} step={1} value={vnd ?? 0} aria-valuetext={vnd === null ? msg("start") : money(vnd)}
            onChange={(e) => editBudget(budgetText(rangeBudget(Number(e.target.value), limit), lang))}
            onKeyDown={(e) => {
              if (["ArrowUp", "ArrowRight", "ArrowDown", "ArrowLeft", "Home", "End"].includes(e.key)) {
                e.preventDefault();
                editBudget(budgetText(rangeBudget(vnd ?? 0, limit, e.key), lang));
              }
            }} />
          <div className="flex justify-between gap-2 text-xs text-slate-600">
            <span>{money(0)}</span><span>{money(limit)}</span>
          </div>
          <p className="text-sm font-semibold">{vnd === null ? msg("start") : money(vnd)}</p>
          {validSaved && <p className="text-xs text-slate-600">{msg("saved", { amount: money(saved) })}</p>}
          <div className="flex flex-wrap gap-2">
            <Button size="sm" variant="secondary" type="button" onClick={reset}>{msg("reset")}</Button>
            <Button size="sm" variant="secondary" type="button"
              disabled={scaleIndex === budgetScales.length - 1} onClick={() => setScaleIndex((n) => n + 1)}>
              {msg("expand")}
            </Button>
          </div>
        </div>}
        <fieldset className="grid gap-3 sm:grid-cols-2">
          <legend className="mb-1 text-sm font-semibold">{msg("equipment")}</legend>
          <p className="text-xs text-slate-600 sm:col-span-2">{msg("equipmentHelp")}</p>
          {(Object.keys(equipment) as EquipmentField[]).map((key) => {
            const [max, digits] = equipment[key];
            const blankRoof = key === "roofAreaM2" && roofValid && roofAreaM2 === null;
            const invalid = (!blankRoof && parseEquipment(fields[key], max, digits) === null)
              || (key === "motorKwEach" && motorCount != null && !pairValid) || errorsByField.has(key);
            return <div key={key} className="min-w-0">
              <label className="mb-1 block text-sm" htmlFor={`${id}-${key}`}>{msg(key)}</label>
              <Input id={`${id}-${key}`} inputMode={digits ? "decimal" : "numeric"} value={fields[key]}
                disabled={key === "motorKwEach" && motorCount === 0}
                aria-invalid={invalid}
                aria-describedby={invalid ? `${id}-${key}-error` : blankRoof ? `${id}-roof-saved` : undefined}
                onChange={(e) => {
                  const value = e.target.value;
                  setFields((old) => ({ ...old, [key]: value,
                    ...(key === "motorCount" && parseEquipment(value, ...equipment.motorCount) === 0
                      ? { motorKwEach: "0" } : {}) }));
                }} />
              {invalid && <p id={`${id}-${key}-error`} className="text-xs text-red-700">
                {key === "motorKwEach" && motorCount != null && motorCount > 0 && motorKwEach === 0
                  ? msg("motorPowerRequired") : msg("invalidNumber", { max: formatNumber(max, lang, 0), digits })}
              </p>}
              {blankRoof && <p id={`${id}-roof-saved`} className="text-xs text-slate-600">
                {constraints.roofAreaM2 == null ? msg("noRoof") : msg("savedRoof", { value: formatNumber(constraints.roofAreaM2, lang) })}
              </p>}
            </div>;
          })}
        </fieldset>
        {!hasEquipment && <p className="text-sm text-slate-600">{msg("noEquipment")}</p>}
      </div>
      <div className="min-w-0 space-y-3 rounded-xl bg-slate-50 p-3 sm:p-4" aria-busy={state.kind === "pending"}>
        <p className="sr-only" aria-live="polite">
          {state.kind === "ready" && (minimumCost ? msg("targetResult") : msg("result", { amount: money(state.data.budgetVnd ?? 0) }))}
        </p>
        {state.kind === "idle" && <p className="text-sm text-slate-600">{msg("waiting")}</p>}
        {state.kind === "pending" && <>
          <p>{minimumCost ? msg("calculatingTarget") : msg("calculating", { amount: money(vnd ?? 0) })}</p>
          <div aria-hidden="true" className="h-16 animate-pulse rounded-lg bg-slate-200" />
        </>}
        {state.kind === "error" && <>
          <p role="alert" className="text-sm text-red-700">{t(`${prefix}.error.${state.error.code}`, {
            defaultValue: msg(`error.${state.error.status === 401 ? "UNAUTHORIZED" : state.error.status === 403 ? "FORBIDDEN" : "UNKNOWN"}`),
          })}</p>
          {(state.error.status === 0 || state.error.status >= 500) &&
            <Button type="button" variant="secondary" size="sm" onClick={retry}>{msg("retry")}</Button>}
        </>}
        {state.kind === "ready" && request && <>
          <BudgetResult data={state.data} />
          <PlanMaccChart plan={state.data} />
          <PlanExplanationPanel periodId={period.id} request={request} plan={state.data} onRefreshPlan={retry} />
        </>}
      </div>
    </div>
  </>;
}

function BudgetResult({ data }: { data: PlanResponse }) {
  const { t, i18n } = useTranslation();
  const msg = (name: string, options?: Record<string, unknown>) => t(`${prefix}.${name}`, options ?? {});
  const lang = i18n.resolvedLanguage ?? i18n.language;
  const n = (value: number, digits = 2) => formatNumber(value, lang, digits);
  const money = (value: number) => msg("amount", { value: n(value, value % 1 === 0 ? 0 : 3) });
  const emissions = (kg: number) => kg > 0 && kg < 10
    ? msg("kg", { value: n(kg, 6) }) : msg("tonnes", { value: n(kg / 1000) });
  const short = (value: number) => value > 0 && value < 0.005 ? `< ${n(0.01)}` : n(value);
  const totals = data.totals;
  const rows = totals ? [
    ...(data.mode === "MIN_COST"
      ? [[msg("investment"), money(totals.investmentVnd)], [msg("annualReduction"), emissions(totals.annualReductionKg)]]
      : [[msg("annualReduction"), emissions(totals.annualReductionKg)], [msg("investment"), money(totals.investmentVnd)]]),
    [msg("payback"), totals.simplePaybackYears != null ? msg("years", { value: short(totals.simplePaybackYears) }) : msg("noPayback")],
    [msg("unspent"), totals.unspentVnd == null ? "—" : money(totals.unspentVnd)],
    [msg("annualSaving"), money(totals.annualSavingVnd)],
    ...(data.basis !== "EQUIPMENT_ONLY" && data.baselineKg != null && totals.remainingKg != null && totals.reductionPct != null
      ? [[msg("beforeAfter"), `${emissions(data.baselineKg)} → ${emissions(totals.remainingKg)}`],
         [msg("reductionPct"), `${short(totals.reductionPct)}%`]]
      : []),
  ] : [];

  return <div className="space-y-3" data-testid="budget-result" data-budget={data.budgetVnd}>
    <h3 className="font-semibold">{data.mode === "MIN_COST" ? msg("targetResult") : msg("result", { amount: money(data.budgetVnd ?? 0) })}</h3>
    {data.assumption && <span className="inline-block rounded-full bg-amber-100 px-2 py-1 text-xs text-amber-900">
      {msg("warning.ASSUMED_DATA")}
    </span>}
    {data.warnings.filter(({ code }) => !["ASSUMED_DATA", "PROJECTED_BASELINE", "EQUIPMENT_ONLY"].includes(code))
      .map(({ code, optionCode }) => <p key={`${code}:${optionCode ?? ""}`} className="text-sm text-amber-900">
        {t(`${prefix}.warning.${code}`, { optionCode, defaultValue: msg("warning.OTHER") })}
      </p>)}
    {data.status === "INFEASIBLE" && <p role="status">
      {msg("infeasible")} {msg(data.budgetVnd == null ? "adjustTarget" : "adjustTargetOrCap")}
    </p>}
    {totals && <dl className="grid grid-cols-2 gap-3">
      {rows.map(([label, value], index) => <div className="min-w-0" key={label}>
        <dt className="text-xs text-slate-600">{label}</dt>
        <dd className={`break-words font-semibold tabular-nums ${index === 0 ? "text-lg text-emerald-900" : "text-sm"}`}>{value}</dd>
      </div>)}
    </dl>}
    {data.basis !== "EQUIPMENT_ONLY" && data.targetMet != null && data.targetReductionPct != null &&
      <p className="text-sm">{msg(data.targetMet ? "targetMet" : "targetMissed", {
        pct: n(data.targetReductionPct), year: data.targetYear == null ? "" : ` (${data.targetYear})`,
      })}</p>}
    {data.items.length > 0 && <ul className="divide-y divide-slate-200 rounded-lg border border-slate-200 bg-white">
      {data.items.map((item) => {
        const name = lang.startsWith("en") ? item.nameEn : item.nameVi;
        const unit = lang.startsWith("en") ? englishUnits[item.code] ?? item.unit : item.unit;
        const quantity = item.code === "VFD_MOTOR" ? `${n(item.lots, 0)} × ${n(item.units / item.lots)} kW`
          : `${n(item.units)} ${unit}`;
        return <li className="min-w-0 space-y-2 p-3" key={item.code} data-option={item.code} data-lots={item.lots}>
          <div className="grid min-w-0 gap-1 text-sm sm:grid-cols-[minmax(0,2fr)_minmax(0,1fr)_minmax(0,1fr)_minmax(0,1fr)]">
            <p className="break-words font-semibold">{name}{item.assumption && <small className="ml-1 text-amber-800">{msg("assumption")}</small>}</p>
            <p>{quantity}</p><p className="break-words">{money(item.investmentVnd)}</p><p className="break-words">{emissions(item.annualReductionKg)}</p>
          </div>
          <details className="break-words text-xs text-slate-600">
            <summary className="cursor-pointer font-medium">{msg("details")}</summary>
            <p className="mt-1">{item.assumptions}</p>
            <p>{msg("source", { source: item.source })}</p>
            <p>{msg("annualSaving")} · {money(item.annualSavingVnd)}</p>
            {item.roofUsedM2 > 0 && <p>{msg("roofUsed", { area: n(item.roofUsedM2) })}</p>}
            {item.code === "SOLAR_ROOFTOP" && <p>{msg("solarAssumption")}</p>}
          </details>
        </li>;
      })}
    </ul>}
  </div>;
}
