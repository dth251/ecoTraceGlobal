# A6: hợp đồng dữ liệu trường xanh / vàng trên màn hình nhập liệu

Tài liệu này chốt: khi nào một trường được tô xanh (tự duyệt), dữ liệu đi từ AI → backend → frontend thế nào, và 3 payload
mẫu để dựng giao diện. Phần AI và backend đã có trong code; giao diện (A6) dựng từ các payload ở cuối.

## 1. Khi nào được hiện xanh

Một trường **xanh (`AUTO_APPROVED`)** khi đồng thời:

1. không có lý do nào cần xem (không thiếu, các kiểm tra xác định không gắn cờ, Gemini không tự báo thấp, các lần đọc
   lại không lệch nhau), và
2. mô hình A4/A5 đã chấm xác suất đọc sai `p_error` ≤ ngưỡng (hiện `0.0095`, mô hình `a5-v1`).

Mọi trường hợp khác là **vàng**:

| Trạng thái | Nghĩa | Hiển thị |
|---|---|---|
| `AUTO_APPROVED` | Tự duyệt | Xanh |
| `NEEDS_REVIEW` | Có lý do cần xem (xem `reasons`) | Vàng |
| `NOT_SCORED` | Chưa chấm được: không có mô hình, chế độ mẫu, hoặc trường mô hình chưa học | Vàng |
| *(trường không có trong `fieldStatus`)* | Trường form không lấy từ AI (vd. ngày đầu kỳ) hoặc bản nháp cũ | Vàng |

**Mặc định an toàn:** thiếu kết quả, kết quả không hợp lệ, `autoApprove.available = false` hoặc trạng thái lạ → coi là vàng.
Người dùng **sửa** một ô xanh thì ô đó thôi xanh (giá trị không còn là giá trị AI đã chấm). Chứng từ đã nhập
(`status = ENTERED`) không còn `fieldStatus`.

### Hai con số nghiệm thu (luôn báo cùng nhau)

Ngưỡng chọn để **cận trên 95% của tỷ lệ sai trong nhóm tự duyệt ≤ 1%** (`targetErrorRate = 0.01`), lấy tỷ lệ tự duyệt
lớn nhất thỏa điều kiện đó.

| Bộ eval | Vai trò | Trường | Tỷ lệ tự duyệt | Sai trong nhóm tự duyệt | Cận trên 95% |
|---|---|---|---|---|---|
| `dataset` + `dataset_holdout` + `dataset_photo` (96 chứng từ) | huấn luyện, chọn ngưỡng | 1094 | 90% số trường không bị gắn cờ | 2 (0,21%) | 0,98% |
| `dataset_holdout2` (36 chứng từ, seed 11) | **nghiệm thu ngoài mẫu** | 408 | 90,7% | 0 (0%) | 0,81% |

Cả 6 trường đọc sai trong bộ nghiệm thu đều bị giữ lại (vàng). Bảng theo từng lần chạy:
`ai-service/eval/reports/auto_approve_history.md`; chạy lại: `python eval/auto_approve.py`.

**Giới hạn:** đây là chứng từ giả lập. Khi có chứng từ thật đã gắn đáp án (P3), phải chạy eval trên đó, huấn luyện và chọn
lại ngưỡng; giao diện không cần đổi vì chỉ đọc `status`.

## 2. Luồng dữ liệu

```
AI  POST /ai/extract-invoice          -> field_status (tên trường AI, snake_case) + auto_approve
BE  POST /api/v1/ai/extract-invoice   -> chuyển tiếp nguyên (AiDtos.ExtractionResponse.fieldStatus/autoApprove)
FE  PUT  /api/v1/documents/{id}/ai-draft   (lưu cả phản hồi làm bản nháp, như hiện nay)
FE  GET  /api/v1/documents/{id}/entry -> fieldStatus (theo TÊN TRƯỜNG FORM, camelCase) + autoApprove
```

Màn hình nhập liệu **chỉ cần đọc `GET /entry`**: backend đã đổi tên trường AI sang tên ô của form.

### Phản hồi AI (`/ai/extract-invoice`)

```json
"field_status": {
  "quantity": {"status": "NEEDS_REVIEW", "p_error": 0.9498, "reasons": ["ambiguous_number", "missing_required"]},
  "invoice_date": {"status": "AUTO_APPROVED", "p_error": 0.0056, "reasons": []},
  "unit_price": {"status": "NOT_SCORED", "p_error": null, "reasons": ["not_scored"]}
},
"auto_approve": {"available": true, "model_version": "a5-v1", "threshold": 0.0095, "target_error_rate": 0.01}
```

Chỉ liệt kê trường có giá trị hoặc có lý do cần xem. Kiểu: `ai-service/app/schemas.py` (`FieldReview`,
`AutoApproveInfo`), `AiDtos.java`, `frontend/src/api/ai.ts` (`AiFieldReview`, `AiAutoApprove`).

### Phản hồi `/entry` (frontend dùng)

```ts
fieldStatus?: Record<string, {           // khóa = tên ô form: totalKwh, endDate, quantity, weightKg...
  status: "AUTO_APPROVED" | "NEEDS_REVIEW" | "NOT_SCORED";
  pError: number | null;                 // có thể vắng khi null
  reasons: string[];
  aiFields: string[];                    // trường AI tạo nên ô này
}>;
autoApprove?: { available: boolean; modelVersion?: string; threshold?: number; targetErrorRate?: number };
```

Kiểu: `frontend/src/types/domain.ts` (`EntryFieldStatus`, `EntryAutoApprove`). Backend bỏ các khóa có giá trị `null`
khỏi JSON, nên `pError`, `modelVersion`... có thể vắng.

Một ô lấy từ nhiều trường AI (vd. `totalKwh` ← `quantity` + `unit`) nhận **trạng thái xấu nhất**, `pError` lớn nhất và
gộp lý do. Cảnh báo `AI_UNCERTAIN` trong `issues` cũng đã gắn theo tên ô form (trước đây hóa đơn điện bị gắn vào
`quantity`, không có trên form).

| Loại chứng từ | Ô form ← trường AI |
|---|---|
| `ELECTRICITY_BILL` | `supplierName` ← supplier; `endDate` ← invoice_date; `totalKwh` ← quantity, unit. (`startDate`, `customerCode` không lấy từ AI → vàng) |
| `FUEL_INVOICE` | `supplier`; `date` ← invoice_date; `fuelType` ← factor_code; `quantity`; `unit` |
| `MATERIAL_INVOICE` | `supplier`; `date` ← invoice_date; `materialGroup` ← material_type, factor_code; `quantityKg` ← quantity, unit |
| `BILL_OF_LADING` | `bolNumber` ← invoice_no; `mode` ← transport_mode; `origin`; `destination`; `weightKg` ← weight_kg; `distanceKm` ← distance_km; `date` ← invoice_date |

### Mã lý do (`reasons`) và gợi ý câu hiển thị

| Mã | Tiếng Việt | English |
|---|---|---|
| `missing_required` | AI không đọc được trường bắt buộc | Required field not found |
| `low_llm_confidence` | AI tự đánh giá chưa chắc | AI reported low confidence |
| `unstable_reads` | Đọc lại nhiều lần ra kết quả khác nhau | Re-reads disagree |
| `ambiguous_number` | Số in trên chứng từ có thể đọc nhiều cách (dấu phân cách) | Number format is ambiguous |
| `arithmetic` | Số lượng × đơn giá không khớp thành tiền | Quantity × unit price ≠ line amount |
| `price_range` | Đơn giá suy ra nằm ngoài khoảng giá thị trường | Implied price outside market range |
| `series_year` | Năm trong ký hiệu hóa đơn khác năm ngày lập | Invoice series year ≠ invoice date year |
| `plausible_range` | Giá trị nằm ngoài khoảng hợp lý | Value outside plausible range |
| `unit_mismatch` | Đơn vị không khớp loại hệ số | Unit does not match the factor |
| `no_factor` | Không xác định được loại nhiên liệu/nguyên liệu | Could not identify the factor |
| `generic_factor` | Chỉ gắn được hệ số nguyên liệu chung | Only a generic factor was matched |
| `missing_distance` | Vận đơn thiếu quãng đường | Missing distance |
| `out_of_scope` | Chứng từ ngoài phạm vi kiểm kê | Document out of inventory scope |
| `model_uncertain` | Mô hình đánh giá khả năng sai cao hơn ngưỡng | Error probability above threshold |
| `not_scored` | Chưa có đánh giá tự động | Not scored |

Mã mới có thể được thêm: giao diện gặp mã lạ thì hiển thị câu chung "Cần đối chiếu với chứng từ gốc".

## 3. Ba payload mẫu (`GET /api/v1/documents/{id}/entry`)

Lấy từ lần chạy thật (backend + AI service + Gemini) trên hóa đơn điện giả lập của bộ eval. Chạy lại:
`python ai-service/scripts/e2e_a6_field_status.py --out payloads.json`.

### 3.1 Tự duyệt (`003_E1_ky_lech_clean.pdf`)

```json
{
  "documentId": "…", "docType": "ELECTRICITY_BILL", "status": "PENDING_ENTRY", "aiDraft": true,
  "data": {"supplierName": "TỔNG CÔNG TY ĐIỆN LỰC DEMO MIỀN BẮC", "customerCode": "",
           "startDate": "2025-08-01", "endDate": "2025-08-16", "totalKwh": 21280.0},
  "issues": [{"field": "startDate", "severity": "WARNING", "code": "AI_BILLING_PERIOD",
              "message": "AI lấy kỳ tính tiền theo ngày hóa đơn, hãy kiểm tra ngày đầu và cuối kỳ"}],
  "fieldStatus": {
    "endDate": {"status": "AUTO_APPROVED", "pError": 0.0092, "reasons": [], "aiFields": ["invoice_date"]},
    "totalKwh": {"status": "AUTO_APPROVED", "pError": 0.0072, "reasons": [], "aiFields": ["quantity", "unit"]},
    "supplierName": {"status": "AUTO_APPROVED", "pError": 0.0016, "reasons": [], "aiFields": ["supplier"]}
  },
  "autoApprove": {"available": true, "modelVersion": "a5-v1", "threshold": 0.00950300562257868, "targetErrorRate": 0.01}
}
```

→ `supplierName`, `endDate`, `totalKwh` xanh; `startDate`, `customerCode` vàng (không có trong `fieldStatus`).

### 3.2 Cần xem (`001_E0_bang_gio_clean.pdf`: hóa đơn giá theo giờ, AI bỏ sót số kWh)

```json
{
  "documentId": "…", "docType": "ELECTRICITY_BILL", "status": "PENDING_ENTRY", "aiDraft": true,
  "data": {"supplierName": "TỔNG CÔNG TY ĐIỆN LỰC DEMO MIỀN BẮC", "customerCode": "",
           "startDate": "2025-02-01", "endDate": "2025-02-28"},
  "issues": [
    {"field": "description", "severity": "WARNING", "code": "AI_UNCERTAIN", "message": "AI chưa chắc trường này, hãy đối chiếu với chứng từ gốc"},
    {"field": "totalKwh", "severity": "WARNING", "code": "AI_UNCERTAIN", "message": "AI chưa chắc trường này, hãy đối chiếu với chứng từ gốc"},
    {"field": "startDate", "severity": "WARNING", "code": "AI_BILLING_PERIOD", "message": "AI lấy kỳ tính tiền theo ngày hóa đơn, hãy kiểm tra ngày đầu và cuối kỳ"},
    {"field": "total_kwh", "severity": "ERROR", "code": "NON_POSITIVE_KWH", "message": "total_kwh must be > 0"}
  ],
  "fieldStatus": {
    "endDate": {"status": "AUTO_APPROVED", "pError": 0.0056, "reasons": [], "aiFields": ["invoice_date"]},
    "totalKwh": {"status": "NEEDS_REVIEW", "pError": 0.9498, "reasons": ["ambiguous_number", "missing_required"],
                 "aiFields": ["quantity", "unit"]},
    "supplierName": {"status": "AUTO_APPROVED", "pError": 0.0014, "reasons": [], "aiFields": ["supplier"]}
  },
  "autoApprove": {"available": true, "modelVersion": "a5-v1", "threshold": 0.00950300562257868, "targetErrorRate": 0.01}
}
```

→ `totalKwh` vàng với 2 lý do; các ô khác như mẫu 3.1. (Lỗi `NON_POSITIVE_KWH` gắn vào `total_kwh` đến từ
`ElectricityRules`, chưa đổi sang tên ô `totalKwh`; thuộc phần backend kiểm tra, ngoài phạm vi A6.)

### 3.3 Chưa có kết quả (bản nháp cũ không có `field_status`, hoặc AI chạy chế độ mẫu)

```json
{
  "documentId": "…", "docType": "ELECTRICITY_BILL", "status": "PENDING_ENTRY", "aiDraft": true,
  "data": {"supplierName": "CÔNG TY ĐIỆN LỰC MẪU MIỀN NAM", "customerCode": "",
           "startDate": "2025-03-01", "endDate": "2025-03-31", "totalKwh": 12660.0},
  "issues": [{"field": "startDate", "severity": "WARNING", "code": "AI_BILLING_PERIOD",
              "message": "AI lấy kỳ tính tiền theo ngày hóa đơn, hãy kiểm tra ngày đầu và cuối kỳ"}],
  "fieldStatus": {},
  "autoApprove": {"available": false}
}
```

→ Không ô nào xanh. Ở chế độ mẫu (`MOCK_MODE=true`), AI trả mọi trường `NOT_SCORED` và `available: false`; kết quả
trên giao diện giống hệt.
