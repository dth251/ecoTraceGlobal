import { useState } from "react";
import { EntryFieldReview, type ReviewFor } from "../EntryFieldReview";
import { useTranslation } from "react-i18next";
import { DatePicker } from "@/components/ui/DatePicker";
import { Input } from "@/components/ui/Input";
import { NumberInput } from "@/components/ui/NumberInput";

export interface ElectricityBillFormProps {
  initialData?: Record<string, unknown>;
  disabled?: boolean;
  reviewFor?: ReviewFor;
  onChange: (data: Record<string, unknown>) => void;
}

export function ElectricityBillForm({ initialData, disabled, onChange, reviewFor }: ElectricityBillFormProps) {
  const { t } = useTranslation();
  const [supplierName, setSupplierName] = useState(String(initialData?.supplierName ?? ""));
  const [customerCode, setCustomerCode] = useState(String(initialData?.customerCode ?? ""));
  const [startDate, setStartDate] = useState(String(initialData?.startDate ?? ""));
  const [endDate, setEndDate] = useState(String(initialData?.endDate ?? ""));
  const [totalKwh, setTotalKwh] = useState<number | null>(
    typeof initialData?.totalKwh === "number" ? initialData.totalKwh : null,
  );

  const emit = (patch: Record<string, unknown>) => {
    onChange({
      supplierName,
      customerCode,
      startDate,
      endDate,
      totalKwh,
      ...patch,
    });
  };

  return (
    <div className="space-y-3">
      <EntryFieldReview review={reviewFor?.("supplierName")}>
        {(description) => <Input
          {...description}
          label={t("entry.supplierName")}
          disabled={disabled}
          value={supplierName}
          onChange={(e) => {
            setSupplierName(e.target.value);
            emit({ supplierName: e.target.value });
          }}
        />}
      </EntryFieldReview>
      <EntryFieldReview review={reviewFor?.("customerCode")}>
        {(description) => <Input
          {...description}
          label={t("entry.customerCode")}
          disabled={disabled}
          value={customerCode}
          onChange={(e) => {
            setCustomerCode(e.target.value);
            emit({ customerCode: e.target.value });
          }}
        />}
      </EntryFieldReview>
      <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
        <EntryFieldReview review={reviewFor?.("startDate")}>
          {(description) => <DatePicker
            {...description}
            label={t("entry.startDate")}
            disabled={disabled}
            value={startDate}
            onChange={(e) => {
              setStartDate(e.target.value);
              emit({ startDate: e.target.value });
            }}
          />}
        </EntryFieldReview>
        <EntryFieldReview review={reviewFor?.("endDate")}>
          {(description) => <DatePicker
            {...description}
            label={t("entry.endDate")}
            disabled={disabled}
            value={endDate}
            onChange={(e) => {
              setEndDate(e.target.value);
              emit({ endDate: e.target.value });
            }}
          />}
        </EntryFieldReview>
      </div>
      <EntryFieldReview review={reviewFor?.("totalKwh")}>
        {(description) => <NumberInput
          {...description}
          label={t("entry.totalKwh")}
          disabled={disabled}
          value={totalKwh}
          onChange={(val) => {
            setTotalKwh(val);
            emit({ totalKwh: val });
          }}
        />}
      </EntryFieldReview>
    </div>
  );
}
