import { lazy, Suspense, useEffect, useRef, useState, type FormEvent } from "react";
import { useTranslation } from "react-i18next";
import { approvedFile } from "@/scope2/invoice";
import { ApiError } from "@/api/client";
import { emissionsApi, type ApprovedElectricity, type Scope2Preview } from "@/api/emissions";
import { Button } from "@/components/ui/Button";
import { Card } from "@/components/ui/Card";
import { DatePicker } from "@/components/ui/DatePicker";
import { Input } from "@/components/ui/Input";
import { Select } from "@/components/ui/Select";
import { formatDate, formatNumber, parseLocaleNumber } from "@/lib/format";
import type { Period } from "@/types/domain";

const timeBands = ["normal", "offPeak", "peak"] as const;
const LocalReview = lazy(() => import("@/scope2/LocalReview"));

/** Ưu tiên cách viết theo ngôn ngữ đang chọn khi một dấu phân cách có thể mang hai nghĩa. */
function parseElectricity(raw: string, lang: string) {
  const text = raw.trim();
  const grouped = lang === "en" ? /^\d{1,3}(,\d{3})+(\.\d+)?$/ : /^\d{1,3}(\.\d{3})+(,\d+)?$/;
  if (grouped.test(text)) return parseLocaleNumber(text.replace(lang === "en" ? /,/g : /\./g, ""));
  return /^\d+(?:[.,]\d+)?$/.test(text) ? parseLocaleNumber(text) : null;
}

export function Scope2PreviewPanel({ period, facilityName }: { period: Period; facilityName?: string }) {
  const { t, i18n } = useTranslation();
  const lang = i18n.language.startsWith("en") ? "en" : "vi";
  const [startDate, setStartDate] = useState("");
  const [endDate, setEndDate] = useState("");
  const [quantityText, setQuantityText] = useState("");
  const [unit, setUnit] = useState<ApprovedElectricity["unit"]>("kWh");
  const [bands, setBands] = useState(["", "", ""]);
  const [running, setRunning] = useState(false);
  const [reviewing, setReviewing] = useState(false);
  const [result, setResult] = useState<Scope2Preview | null>(null);
  const [error, setError] = useState<string | null>(null);
  const resultPanel = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (result && window.matchMedia("(max-width: 1279px)").matches) {
      resultPanel.current?.scrollIntoView({ block: "start" });
    }
  }, [result]);

  const clearResult = () => {
    setResult(null);
    setError(null);
  };

  function fillExample() {
    const monthEnd = new Date(`${period.startDate}T00:00:00Z`);
    monthEnd.setUTCMonth(monthEnd.getUTCMonth() + 1, 0);
    const firstMonthEnd = monthEnd.toISOString().slice(0, 10);
    setStartDate(period.startDate);
    setEndDate(firstMonthEnd < period.endDate ? firstMonthEnd : period.endDate);
    setQuantityText("1000");
    setUnit("kWh");
    setBands(["", "", ""]);
    clearResult();
  }

  async function loadApproved(file: File) {
    setRunning(true);
    clearResult();
    try {
      applyApproved(approvedFile.parse(JSON.parse(await file.text())));
    } catch {
      setError(t("scope2Preview.invalidFile"));
    } finally {
      setRunning(false);
    }
  }

  function applyApproved(approved: ApprovedElectricity) {
    const display = new Intl.NumberFormat(lang, { useGrouping: false, maximumFractionDigits: 6 });
    setStartDate(approved.startDate);
    setEndDate(approved.endDate);
    setQuantityText(display.format(approved.quantity));
    setUnit(approved.unit);
    const amounts = approved.bandQuantities ?? [];
    setBands(Array.from({ length: Math.max(timeBands.length, amounts.length) }, (_, i) =>
      i < amounts.length ? display.format(amounts[i]) : ""));
    clearResult();
    setReviewing(false);
  }

  async function preview(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    clearResult();
    const quantity = parseElectricity(quantityText, lang);
    if (quantity === null || quantity <= 0) {
      setError(t("scope2Preview.errors.quantity"));
      return;
    }
    const suppliedBands = bands
      .filter((amount) => amount.trim() !== "")
      .map((amount) => parseElectricity(amount, lang));
    if (suppliedBands.some((amount) => amount === null)) {
      setError(t("scope2Preview.errors.bandQuantities"));
      return;
    }

    setRunning(true);
    try {
      const approved = {
        startDate,
        endDate,
        quantity,
        unit,
        ...(suppliedBands.length > 0
          ? { bandQuantities: suppliedBands.filter((amount): amount is number => amount !== null) }
          : {}),
      };
      setResult(await emissionsApi.previewScope2(period.id, approved));
    } catch (err) {
      if (err instanceof ApiError) {
        const first = Array.isArray(err.details)
          ? (err.details[0] as { code?: string; field?: string } | undefined)
          : undefined;
        const code = first?.code ?? first?.field ?? err.code;
        setError(t(`scope2Preview.errors.${code}`, { defaultValue: err.message }));
      } else {
        setError(t("scope2Preview.errors.unavailable"));
      }
    } finally {
      setRunning(false);
    }
  }

  const factorUnit = result?.factor.unitNumerator === "kgCO2e" ? "kg CO₂e" : result?.factor.unitNumerator;
  const dates = `${formatDate(period.startDate, lang)} – ${formatDate(period.endDate, lang)}`;

  return (
    <Card className="overflow-hidden !p-0" id="scope2-preview" aria-labelledby="scope2-title">
      <div className="border-b border-brand-100 bg-brand-50/80 px-4 py-5 sm:px-6">
        <h2 id="scope2-title" className="text-xl font-extrabold text-ink">
          {t("scope2Preview.title")}
        </h2>
        <p className="mt-1 text-sm leading-relaxed text-slate-700">{t("scope2Preview.description")}</p>
        <dl className="mt-3 flex flex-wrap gap-x-5 gap-y-1 text-xs text-slate-700">
          {facilityName && (
            <div className="flex flex-wrap items-baseline gap-x-1.5">
              <dt className="font-semibold">{t("scope2Preview.facility")}</dt>
              <dd>{facilityName}</dd>
            </div>
          )}
          <div className="flex flex-wrap items-baseline gap-x-1.5">
            <dt className="font-semibold">{t("scope2Preview.reportingPeriod")}</dt>
            <dd>
              {period.name} · {dates}
            </dd>
          </div>
        </dl>
      </div>

      <div className="space-y-3 px-4 pt-4 sm:px-6">
        <Button type="button" variant="secondary" disabled={running} onClick={() => setReviewing(!reviewing)}>
          {reviewing ? "Đóng bộ đọc" : "Mở hóa đơn tại máy · XML, PDF, ảnh"}
        </Button>
        {reviewing && <Suspense fallback={<p>Đang mở…</p>}><LocalReview approve={applyApproved} /></Suspense>}
      </div>
      <div hidden={reviewing}>
      <div className="grid divide-y divide-slate-200 xl:grid-cols-[minmax(0,1.3fr)_minmax(0,1fr)] xl:divide-x xl:divide-y-0">
        <form onSubmit={preview} onChange={clearResult} className="space-y-4 p-4 sm:p-6">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h3 className="font-bold text-ink">{t("scope2Preview.inputHeading")}</h3>
            <Button type="button" size="sm" variant="secondary" disabled={running} onClick={fillExample}>
              {t("scope2Preview.example")}
            </Button>
          </div>
          <label className="block text-sm font-medium text-ink">
            {t("scope2Preview.approvedFile")}
            <input type="file" accept=".json,application/json" disabled={running}
              className="mt-1 block w-full text-sm"
              onChange={(event) => {
                const file = event.target.files?.[0];
                event.target.value = "";
                if (file) void loadApproved(file);
              }} />
          </label>
          <div className="grid grid-cols-[minmax(0,1fr)_6.25rem] items-start gap-3">
            <Input
              label={t("scope2Preview.quantity")}
              value={quantityText}
              onChange={(event) => setQuantityText(event.target.value)}
              inputMode="decimal"
              placeholder={t(`scope2Preview.quantityExample.${unit}`)}
              hint={t("scope2Preview.quantityHint")}
              disabled={running}
            />
            <Select
              label={t("scope2Preview.unit")}
              value={unit}
              options={[
                { value: "kWh", label: "kWh" },
                { value: "MWh", label: "MWh" },
              ]}
              onChange={(event) => {
                setUnit(event.target.value === "MWh" ? "MWh" : "kWh");
                clearResult();
              }}
              disabled={running}
            />
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <DatePicker
              label={t("scope2Preview.startDate")}
              value={startDate}
              lang={lang === "vi" ? "vi-VN" : "en-GB"}
              required
              disabled={running}
              onChange={(event) => setStartDate(event.target.value)}
            />
            <DatePicker
              label={t("scope2Preview.endDate")}
              value={endDate}
              lang={lang === "vi" ? "vi-VN" : "en-GB"}
              required
              disabled={running}
              onChange={(event) => setEndDate(event.target.value)}
            />
          </div>
          <p className="text-xs text-slate-600">
            {startDate && endDate
              ? t("scope2Preview.selectedDates", {
                  start: formatDate(startDate, lang),
                  end: formatDate(endDate, lang),
                })
              : t("scope2Preview.dateHint")}
          </p>
          <details className="border-t border-slate-100 pt-3">
            <summary className="w-fit cursor-pointer text-sm font-semibold text-brand-700">
              {t("scope2Preview.bands")}
            </summary>
            <div className="mt-2 grid gap-3 sm:grid-cols-3">
              {bands.map((amount, index) => (
                <Input
                  key={index}
                  label={timeBands[index] ? t(`scope2Preview.${timeBands[index]}`) : t("scope2Preview.extraBand", { n: index + 1 })}
                  value={amount}
                  onChange={(event) => {
                    const value = event.target.value;
                    setBands((previous) => previous.map((amount, i) => (i === index ? value : amount)));
                  }}
                  inputMode="decimal"
                  disabled={running}
                />
              ))}
            </div>
          </details>
          <Button type="submit" loading={running} className="w-full sm:w-auto">
            {t("scope2Preview.submit")}
          </Button>
          {error && (
            <p role="alert" className="rounded-md bg-danger-light px-3 py-2 text-sm text-danger-dark">
              {error}
            </p>
          )}
        </form>

        <div ref={resultPanel} className="min-w-0 scroll-mt-40 space-y-3 bg-slate-50/70 p-4 sm:p-6">
          <h3 className="font-bold text-ink">{t("scope2Preview.resultHeading")}</h3>
          <div aria-live="polite">
            {result ? (
              <div className="space-y-4">
                <div className="rounded-xl border border-brand-100 bg-white px-4 py-3">
                  <p className="text-sm font-medium text-slate-700">{t("scope2Preview.emissions")}</p>
                  <p className="mt-1 break-words text-3xl font-extrabold tracking-tight text-brand-800 tabular-nums">
                    {formatNumber(result.co2eKg, lang, 6)}{" "}
                    <span className="whitespace-nowrap text-base">kg CO₂e</span>
                  </p>
                  <p className="mt-2 break-words text-sm text-slate-700 tabular-nums">
                    {formatNumber(result.electricityKwh, lang, 6)} kWh ×{" "}
                    {formatNumber(result.factor.value, lang, 8)} {factorUnit}/{result.factor.unitDenominator}
                  </p>
                </div>
                <div className="text-sm leading-relaxed text-slate-700">
                  <p className="font-semibold text-ink">{t("scope2Preview.factorHeading")}</p>
                  <p className="break-words">
                    {result.factor.source} ({result.factor.sourceYear})
                  </p>
                  <p className="mt-1 break-words text-xs">
                    {result.factor.code} · {result.factor.region} ·{" "}
                    {t("scope2Preview.version", { version: result.factor.version })}
                  </p>
                </div>
                {result.warnings.length > 0 && (
                  <div className="rounded-lg bg-warning-light px-3 py-2 text-sm text-warning-dark">
                    <p className="font-semibold">{t("scope2Preview.reviewHeading")}</p>
                    <ul className="mt-1 list-disc space-y-1 pl-5">
                      {result.warnings.map((warning) => (
                        <li key={warning.code}>
                          {t(`scope2Preview.warnings.${warning.code}`, {
                            defaultValue: warning.message,
                            months: warning.months.join(", "),
                          })}
                        </li>
                      ))}
                    </ul>
                  </div>
                )}
              </div>
            ) : (
              <div className="rounded-xl border border-slate-200 bg-white px-4 py-3 text-sm leading-relaxed text-slate-700">
                <p className="font-semibold text-ink">{t("scope2Preview.formula")}</p>
                <p className="mt-1">{t("scope2Preview.factorHelp")}</p>
              </div>
            )}
          </div>
          <p className="text-xs leading-relaxed text-slate-600">{t("scope2Preview.previewNote")}</p>
        </div>
      </div>
      </div>
    </Card>
  );
}
