import { useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { Button } from "@/components/ui/Button";
import { ValidationMessages } from "@/pages/documents/entry/ValidationMessages";
import { BillOfLadingForm } from "@/pages/documents/entry/forms/BillOfLadingForm";
import { ElectricityBillForm } from "@/pages/documents/entry/forms/ElectricityBillForm";
import { FuelInvoiceForm } from "@/pages/documents/entry/forms/FuelInvoiceForm";
import { MaterialInvoiceForm } from "@/pages/documents/entry/forms/MaterialInvoiceForm";
import type { DocType, EntryFieldStatus, ValidationIssue } from "@/types/domain";
import type { ReviewFor } from "./EntryFieldReview";

export interface EntryFormProps {
  docType: DocType;
  initialData?: Record<string, unknown>;
  showFieldReview?: boolean;
  fieldStatus?: Record<string, EntryFieldStatus>;
  issues?: ValidationIssue[];
  disabled?: boolean;
  onSave: (data: Record<string, unknown>, acknowledgeWarnings: boolean) => void;
  onSaveAndNext?: (data: Record<string, unknown>, acknowledgeWarnings: boolean) => void;
  onReject?: () => void;
}

export function EntryForm({
  docType,
  initialData,
  showFieldReview = false,
  fieldStatus,
  issues = [],
  disabled = false,
  onSave,
  onSaveAndNext,
  onReject,
}: EntryFormProps) {
  const { t } = useTranslation();
  const [formData, setFormData] = useState<Record<string, unknown>>(initialData ?? {});
  const [ackWarnings, setAckWarnings] = useState(false);
  const [edited, setEdited] = useState<Set<string>>(() => new Set());
  const fields = useRef<HTMLDivElement>(null);
  const lastFocused = useRef<HTMLElement | null>(null);
  const reviewFor: ReviewFor = (field) => {
    if (!showFieldReview) return undefined;
    const scored = fieldStatus?.[field];
    if (edited.has(field)) return { status: "edited", reasons: [] };
    if (scored?.status === "AUTO_APPROVED" && typeof scored.pError === "number"
      && Number.isFinite(scored.pError) && scored.pError >= 0 && scored.pError <= 1) {
      return { status: "approved", reasons: [] };
    }
    return {
      status: "review",
      reasons: Array.isArray(scored?.reasons) && scored.reasons.length
        ? scored.reasons.filter((reason) => typeof reason === "string") : ["not_scored"],
    };
  };
  const updateForm = (data: Record<string, unknown>) => {
    const changed = Object.keys(data).filter((key) =>
      reviewFor(key)?.status === "approved" && !Object.is(data[key] ?? "", (formData[key] ?? initialData?.[key]) ?? ""),
    );
    if (changed.length) setEdited((previous) => new Set([...previous, ...changed]));
    setFormData(data);
  };
  const nextReview = () => {
    const controls = Array.from(fields.current?.querySelectorAll<HTMLElement>(
      '[data-entry-review="review"] :is(input, select, button):enabled:not([aria-hidden="true"])',
    ) ?? []);
    const current = controls.indexOf(document.activeElement as HTMLElement);
    const last = current < 0 && lastFocused.current ? controls.indexOf(lastFocused.current) : current;
    const next = controls[(last + 1) % controls.length];
    next?.focus();
    lastFocused.current = next ?? null;
  };
  const formProps = { initialData, disabled, onChange: updateForm, reviewFor };

  // Backend kiểm tra lại mỗi lần lưu; chỉ chặn khi còn cảnh báo chưa xác nhận
  const hasWarnings = issues.some((i) => i.severity === "WARNING");
  const canSubmit = !disabled && (!hasWarnings || ackWarnings);

  return (
    <div className="card-surface flex h-full flex-col justify-between space-y-5 p-6">
      <div className="entry-review-fields space-y-4" ref={fields}>
        {showFieldReview && !disabled && (
          <Button type="button" variant="secondary" size="sm"
            className="hidden [.entry-review-fields:has([data-entry-review=review])_&]:inline-flex" onClick={nextReview}>
            {t("entry.review.next")}
          </Button>
        )}
        {docType === "ELECTRICITY_BILL" && (
          <ElectricityBillForm {...formProps} />
        )}
        {docType === "FUEL_INVOICE" && (
          <FuelInvoiceForm {...formProps} />
        )}
        {docType === "MATERIAL_INVOICE" && (
          <MaterialInvoiceForm {...formProps} />
        )}
        {(docType === "BILL_OF_LADING" || docType === "OTHER") && (
          <BillOfLadingForm {...formProps} />
        )}

        <ValidationMessages issues={issues} />

        {hasWarnings && (
          <label className="flex items-center gap-2 text-sm text-warning-dark">
            <input
              type="checkbox"
              checked={ackWarnings}
              onChange={(e) => setAckWarnings(e.target.checked)}
              className="h-4 w-4 rounded border-slate-300 accent-brand-700"
            />
            <span>{t("entry.acknowledgeWarnings")}</span>
          </label>
        )}
      </div>

      {!disabled && (
        <div className="flex items-center justify-between pt-2">
          {onReject ? (
            <Button variant="ghost" size="sm" onClick={onReject}>
              {t("entry.rejectDoc")}
            </Button>
          ) : (
            <span />
          )}
          <div className="flex items-center gap-2">
            <Button disabled={!canSubmit} onClick={() => onSave(formData, ackWarnings)}>
              {t("common.save")}
            </Button>
            {onSaveAndNext && (
              <Button disabled={!canSubmit} onClick={() => onSaveAndNext(formData, ackWarnings)}>
                {t("entry.saveAndNext")}
              </Button>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
