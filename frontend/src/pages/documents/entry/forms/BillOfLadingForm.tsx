import { useState } from "react";
import { EntryFieldReview, type ReviewFor } from "../EntryFieldReview";
import { useTranslation } from "react-i18next";
import { DatePicker } from "@/components/ui/DatePicker";
import { Input } from "@/components/ui/Input";
import { NumberInput } from "@/components/ui/NumberInput";
import { Select } from "@/components/ui/Select";

export interface BillOfLadingFormProps {
  initialData?: Record<string, unknown>;
  disabled?: boolean;
  reviewFor?: ReviewFor;
  onChange: (data: Record<string, unknown>) => void;
}

const num = (v: unknown) => (typeof v === "number" ? v : null);

export function BillOfLadingForm({ initialData, disabled, onChange, reviewFor }: BillOfLadingFormProps) {
  const { t } = useTranslation();
  const [bolNumber, setBolNumber] = useState(String(initialData?.bolNumber ?? ""));
  const [date, setDate] = useState(String(initialData?.date ?? ""));
  const [mode, setMode] = useState(String(initialData?.mode ?? "SEA"));
  const [origin, setOrigin] = useState(String(initialData?.origin ?? ""));
  const [destination, setDestination] = useState(String(initialData?.destination ?? ""));
  const [weightKg, setWeightKg] = useState<number | null>(num(initialData?.weightKg));
  const [distanceKm, setDistanceKm] = useState<number | null>(num(initialData?.distanceKm));

  const emit = (patch: Record<string, unknown>) => {
    onChange({ bolNumber, date, mode, origin, destination, weightKg, distanceKm, ...patch });
  };

  return (
    <div className="space-y-4">
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <EntryFieldReview review={reviewFor?.("bolNumber")}>
          {(description) => <Input
            {...description}
            label="Số vận đơn"
            disabled={disabled}
            value={bolNumber}
            onChange={(e) => {
              setBolNumber(e.target.value);
              emit({ bolNumber: e.target.value });
            }}
          />}
        </EntryFieldReview>
        <EntryFieldReview review={reviewFor?.("date")}>
          {(description) => <DatePicker
            {...description}
            label={t("entry.date")}
            disabled={disabled}
            value={date}
            onChange={(e) => {
              setDate(e.target.value);
              emit({ date: e.target.value });
            }}
          />}
        </EntryFieldReview>
      </div>
      <EntryFieldReview review={reviewFor?.("mode")}>
        {(description) => <Select
          {...description}
          label="Phương thức vận tải"
          disabled={disabled}
          value={mode}
          onChange={(e) => {
            setMode(e.target.value);
            emit({ mode: e.target.value });
          }}
          options={[
            { value: "SEA", label: t("activities.subTypes.SEA") },
            { value: "ROAD", label: t("activities.subTypes.ROAD") },
          ]}
        />}
      </EntryFieldReview>
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <EntryFieldReview review={reviewFor?.("origin")}>
          {(description) => <Input
            {...description}
            label="Nơi đi"
            disabled={disabled}
            value={origin}
            onChange={(e) => {
              setOrigin(e.target.value);
              emit({ origin: e.target.value });
            }}
          />}
        </EntryFieldReview>
        <EntryFieldReview review={reviewFor?.("destination")}>
          {(description) => <Input
            {...description}
            label="Nơi đến"
            disabled={disabled}
            value={destination}
            onChange={(e) => {
              setDestination(e.target.value);
              emit({ destination: e.target.value });
            }}
          />}
        </EntryFieldReview>
      </div>
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <EntryFieldReview review={reviewFor?.("weightKg")}>
          {(description) => <NumberInput
            {...description}
            label="Khối lượng (kg)"
            disabled={disabled}
            value={weightKg}
            onChange={(val) => {
              setWeightKg(val);
              emit({ weightKg: val });
            }}
          />}
        </EntryFieldReview>
        <EntryFieldReview review={reviewFor?.("distanceKm")}>
          {(description) => <NumberInput
            {...description}
            label={t("entry.distanceKm")}
            disabled={disabled}
            value={distanceKm}
            onChange={(val) => {
              setDistanceKm(val);
              emit({ distanceKm: val });
            }}
          />}
        </EntryFieldReview>
      </div>
    </div>
  );
}
