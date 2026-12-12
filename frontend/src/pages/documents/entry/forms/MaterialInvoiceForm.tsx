import { useState } from "react";
import { DatePicker } from "@/components/ui/DatePicker";
import { Input } from "@/components/ui/Input";
import { NumberInput } from "@/components/ui/NumberInput";
import { Select } from "@/components/ui/Select";

export interface MaterialInvoiceFormProps {
  initialData?: Record<string, unknown>;
  disabled?: boolean;
  onChange: (data: Record<string, unknown>) => void;
}

export function MaterialInvoiceForm({ initialData, disabled, onChange }: MaterialInvoiceFormProps) {
  const [supplier, setSupplier] = useState(String(initialData?.supplier ?? ""));
  const [materialGroup, setMaterialGroup] = useState(String(initialData?.materialGroup ?? "STEEL"));
  const [date, setDate] = useState(String(initialData?.date ?? ""));
  const [quantityKg, setQuantityKg] = useState<number | null>(
    typeof initialData?.quantityKg === "number" ? initialData.quantityKg : null,
  );

  const emit = (patch: Record<string, unknown>) => {
    onChange({ supplier, materialGroup, date, quantityKg, ...patch });
  };

  return (
    <div className="space-y-3">
      <Input
        label="Nhà cung cấp nguyên liệu"
        disabled={disabled}
        value={supplier}
        onChange={(e) => {
          setSupplier(e.target.value);
          emit({ supplier: e.target.value });
        }}
      />
      <Select
        label="Nhóm vật liệu"
        disabled={disabled}
        value={materialGroup}
        onChange={(e) => {
          setMaterialGroup(e.target.value);
          emit({ materialGroup: e.target.value });
        }}
        options={[
          { value: "STEEL", label: "Thép" },
          { value: "STEEL_EAF", label: "Thép lò điện, thép phế" },
          { value: "ALUMINIUM", label: "Nhôm nguyên sinh" },
          { value: "ALUMINIUM_RECYCLED", label: "Nhôm tái chế" },
          { value: "PLASTIC", label: "Nhựa" },
          { value: "PAPER", label: "Giấy, carton" },
          { value: "COTTON", label: "Bông, sợi" },
          { value: "COTTON_FIBRE", label: "Bông xơ" },
          { value: "COTTON_YARN", label: "Sợi bông" },
          { value: "POLYESTER", label: "Sợi polyester" },
          { value: "POLYESTER_RECYCLED", label: "Polyester tái chế" },
          { value: "WOOD_SAWN", label: "Gỗ xẻ" },
          { value: "PLYWOOD", label: "Ván ép" },
          { value: "MDF", label: "Ván MDF" },
          { value: "GENERIC", label: "Khác (hệ số mặc định)" },
        ]}
      />
      <DatePicker
        label="Ngày hóa đơn"
        disabled={disabled}
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          emit({ date: e.target.value });
        }}
      />
      <NumberInput
        label="Khối lượng (kg)"
        disabled={disabled}
        value={quantityKg}
        onChange={(val) => {
          setQuantityKg(val);
          emit({ quantityKg: val });
        }}
      />
    </div>
  );
}
