# B7 · Hướng dẫn agent triển khai giải thích kết quả đối chiếu hồ sơ

**Người phụ trách** Hoàng · **Thời lượng dự kiến** 17–19/12 · **Phạm vi** Python FastAPI, Spring Boot, React, kiểm thử và bàn giao.

> Đọc hết tài liệu trước khi sửa. Triển khai theo các quyết định bên dưới. Chỉ làm B7. Không tự commit, push, merge, đổi nhánh, sửa CI, sửa dữ liệu làm việc hoặc ghi đè thay đổi đang có của người khác.

## 1. Người dùng sẽ nhận được gì?

Tại **Tổng quan → Kiểm tra hồ sơ**, người dùng chọn xưởng và kỳ, bấm **Kiểm tra lại và giải thích**, mở từng dòng để hiểu chuyện gì xảy ra, nên kiểm tra gì tiếp và bấm vào chứng từ liên quan. Có tiếng Việt và tiếng Anh. Khi AI không sẵn sàng, họ vẫn thấy kết quả kiểm tra gốc.

Ví dụ chạy thử với chứng từ hư cấu trong cùng kỳ. Vận đơn `VD-07.png` có hai hóa đơn cùng phù hợp. B5 trả `WARNING` và lý do `AMBIGUOUS`. Thẻ hiển thị như sau khi dùng câu mẫu mặc định.

> **Cảnh báo** · Có 1/1 vận đơn cần kiểm tra.
>
> **Giải thích**
>
> Có nhiều hóa đơn cùng xếp hạng cao nhất nên chưa thể chọn một hóa đơn cho vận đơn này.
>
> **Việc nên làm**
>
> Đối chiếu bên gửi trên vận đơn với bên bán trên từng hóa đơn.
>
> **Vận đơn** [VD-07.png] · **Hóa đơn cần đối chiếu** [HD-01.png] [HD-02.png]

Các tên trong ngoặc vuông minh họa liên kết thật. Không lấy tên file làm số hóa đơn pháp lý. Không thêm “1.250 kg” vào câu này vì B5 hiện không trả khối lượng gốc trong `unmatchedDetails`. Khi sửa bên gửi rồi kiểm tra lại, nếu B5 đã chọn HD-01 thì chỉ dẫn VD-07 và HD-01 trong lời giải thích cặp này.

### Đọc nhanh cho Hoàng

- **B5** tìm cặp vận đơn và hóa đơn. **B7** dùng chính kết quả đó để giải thích vì sao cần xem lại, kèm file cần mở. **B8** là thẻ đã có sẵn để hiển thị.
- **Câu mẫu** là lời giải thích được viết trước, có chỗ để chương trình điền số. **Gemini** giúp chọn việc nên làm khi có nhiều cách kiểm tra phù hợp. Khi không có khóa, câu mẫu vẫn chạy được.
- **Fixture** là dữ liệu mẫu kèm đáp án để chấm tự động. **Mock** là giả lập phản hồi của một thành phần. **Live** là chạy qua các dịch vụ thật của dự án. Cần xem riêng Gemini có được gọi hay không.
- **ID file** mở chứng từ gốc. **ID hoạt động** mở dòng dữ liệu đã nhập từ chứng từ. Một ID không thay thế được ID kia.

### Cách dùng tài liệu

- Mục 2–4 chốt phạm vi, kiến trúc và hợp đồng. Đọc trước khi tách việc.
- Mục 5–7 quy định dữ liệu, từng câu và phần AI. Mục 8–9 quy định Java và giao diện.
- Mục 10–13 quy định test, dữ liệu mẫu, lệnh chạy, bằng chứng và tiêu chí hoàn thành. Thay đổi tài liệu nghiệm thu sau khi chạy thật.
- Nếu được giao chạy song song, tách tối đa ba phần Python, Java, React. Chốt fixture ở mục 4 trước. Chủ phần Python tạo fixture nội bộ, Java tạo fixture công khai, React đọc fixture công khai. Một người tổng hợp chạy xuyên suốt. Nếu làm tuần tự, theo đúng thứ tự trên.

## 2. Kiểm tra hiện trạng trước khi viết

Mốc đã đọc là cây mã của `origin/main` tại `284982b` sau PR #11, cùng nội dung với `3d15098`. Lúc bắt đầu, chạy `git status --short --branch`, `git log -1 --oneline` và kiểm tra lại các tệp sau trên nhánh được giao. Không buộc checkout mốc này. Nếu nhánh đã có một phần B7, tái sử dụng và kiểm tra theo hợp đồng, không tạo endpoint thứ hai cùng chức năng.

| Đọc trong repo | Điều phải giữ |
|---|---|
| [Backlog B7](task-backlog.md#L132), [kế hoạch của Hoàng](ke-hoach-hoang.md#L149), [ca B5](huong-dan-agent-p3-b5.md#L151) | Giải thích B3–B6, trích dẫn chứng từ, kiểm tra đầu ra, có đường lui khi Gemini lỗi. |
| [ReconciliationController](../backend/src/main/java/com/ecotrace/reconciliation/ReconciliationController.java), [ReconciliationService](../backend/src/main/java/com/ecotrace/reconciliation/ReconciliationService.java), [ReconciliationReport](../backend/src/main/java/com/ecotrace/reconciliation/ReconciliationReport.java), [CheckResult](../backend/src/main/java/com/ecotrace/reconciliation/CheckResult.java) | `GET /api/v1/reconciliation?periodId=…` kiểm tra quyền theo tổ chức và tính lại mỗi lần. Báo cáo không được lưu. Mỗi lần chạy có `checkedAt` mới. |
| [Các check](../backend/src/main/java/com/ecotrace/reconciliation/check), [ShipmentMatchCheck](../backend/src/main/java/com/ecotrace/reconciliation/check/ShipmentMatchCheck.java), [ShipmentMatchClient](../backend/src/main/java/com/ecotrace/reconciliation/ShipmentMatchClient.java) | Chỉ backend quyết định trạng thái, ngưỡng, số và cặp đã chọn. `documentIds` của B5 có thể gồm nhiều vận đơn lẫn hóa đơn. Dùng chi tiết từng cặp để dẫn đúng file. |
| [PassportReadinessService](../backend/src/main/java/com/ecotrace/passport/PassportReadinessService.java), [passport.py](../ai-service/app/services/passport.py) | B9 dùng lại `reconciliation.run`. Cấm đặt lời gọi B7 trong `run`, check, tính điểm hoặc luồng cấp hộ chiếu. |
| [main.py](../ai-service/app/main.py), [schemas.py](../ai-service/app/schemas.py), [gemini_client.py](../ai-service/app/gemini_client.py), [usage.py](../ai-service/app/usage.py), [AiDtos](../backend/src/main/java/com/ecotrace/ai/dto/AiDtos.java) | Dùng cấu hình hiện tại. Tách cách gọi Gemini có giới hạn thời gian cho B7. Giữ hành vi cũ của đọc chứng từ, M1, B5, D3. |
| [ReconciliationCard](../frontend/src/pages/dashboard/ReconciliationCard.tsx), [useReconciliation](../frontend/src/queries/useReconciliation.ts), [DocumentsPage](../frontend/src/pages/documents/DocumentsPage.tsx), [DocumentInspection](../frontend/src/pages/documents/DocumentInspection.tsx) | B8 đã có thông điệp VI/EN, liên kết hoạt động và file. Trang chứng từ lọc bằng `documentId` trong kỳ hiện tại. Giữ đường xem cho người chỉ có quyền đọc. |

**Mốc trước sửa.** Dùng môi trường cô lập ở mục 12, tạo ca trống và ca mơ hồ ở mục 11. Viết helper tạo dữ liệu trước, lúc này bỏ qua các bước gọi POST giải thích vì route chưa có. Gọi GET thật bằng token người thử, ghi cấu trúc có thật, trạng thái, mã lý do và cặp ID đã thay bằng UUID giả trong ghi chú kiểm thử. Đối chiếu cả trường bị thiếu do Spring `non_null`. Nếu chưa chạy được stack, dựng fixture theo mã nguồn, đánh dấu chưa đối chiếu HTTP thật và quay lại chạy trước khi bàn giao. Không đưa token hay phản hồi doanh nghiệp vào Git.

### Giới hạn

- Chỉ giải thích `MASS_BALANCE`, `ENERGY_INTENSITY`, `SHIPMENT_MATCH`, `PERIOD_CONTINUITY`. `ANOMALY_DETECTION` của M2 và mã lạ giữ nguyên trên thẻ, không đưa vào B7. Không suy ra trạng thái chung từ bốn dòng vì báo cáo có thể có thêm check khác.
- Giữ B3–B6, quyết định ghép, `details`, thông điệp, ngưỡng, thứ tự, `canIssue`, dữ liệu hoạt động và quyền hiện tại. Không sửa P3/P4/M1, tối ưu D3/D4/D6, không OCR lại, không huấn luyện, không tự chỉnh chứng từ.
- Không migration, bảng mới, thư viện mới, lưu giải thích lâu dài hay lưu prompt. Tiếp tục ghi số đo K5 hiện có. Không gửi ảnh, tên thật, mã thuế, địa chỉ, tên file, số chứng từ, mô tả tự do hoặc khóa cho Gemini.
- B7 dùng dữ liệu tổng hợp và các ID file từ kết quả đã tính. Mô hình chọn cách hướng dẫn trong danh sách đã duyệt. Python điền số và câu. Spring xác thực và gắn tên file từ PostgreSQL. React hiển thị văn bản thường.

## 3. Luồng gọi đã chọn

1. Mở dashboard và nút tải lại cũ vẫn dùng GET B8. Không tự gọi B7 khi render, đổi ngôn ngữ, focus cửa sổ, mở một dòng, vào trang hộ chiếu hoặc sau khi lưu chứng từ.
2. Nút mới gửi đúng một `POST /api/v1/reconciliation/explain?periodId=<uuid>`, không body. Đây là thao tác đọc có thể tốn chi phí. Dùng phiên xác thực hiện có, không mở thêm đường dẫn public. Không nhận báo cáo, danh sách ID, tên tổ chức, ngôn ngữ hoặc prompt do trình duyệt cung cấp.
3. Spring kiểm tra kỳ, gọi `reconciliation.run(orgId, period)` đúng một lần cho POST. Kết thúc transaction đọc của `run` trước khi gọi dịch vụ B7. B5/M2 có thể gọi dịch vụ riêng trong lúc chạy các check như hiện tại. Không chạy thêm GET để lấy lại kết quả. Không so với `checkedAt` của GET cũ để buộc trùng.
4. Spring lọc chứng từ, dựng tối đa 8 mục giải thích, gọi **một** `POST /ai/explain-reconciliation` nội bộ cho cả báo cáo nếu có mục hợp lệ và dịch vụ bật. FastAPI kiểm tra dữ liệu, tạo câu mẫu song ngữ, có thể gọi Gemini **tối đa một lần** cho toàn lô.
5. Spring trả `{report, explanations}` của cùng lần kiểm tra. React thay toàn bộ báo cáo đang xem và lời giải thích một cách đồng thời. Nếu người dùng sửa dữ liệu giữa GET và POST, số liệu mới của POST là số hiển thị. Dòng tóm tắt và liên kết phải cùng kỳ với lời giải thích.
6. Mất riêng B7 vẫn trả HTTP 200 kèm báo cáo gốc và nguồn dự phòng. Lỗi khi lấy kỳ hoặc chạy đối chiếu phải giữ lỗi HTTP thực. Không bịa một báo cáo trống để trả 200.

## 4. Hợp đồng cố định

### 4.1. Spring ↔ FastAPI

Dùng JSON UTF-8, tên trường `snake_case`. Tạo `ai-service/tests/fixtures/b7/ambiguous.request.json` từ ví dụ này. Không chuyển cả `CheckResult` sang FastAPI.

```json
{
  "items": [
    {
      "key": "SHIPMENT_MATCH:0",
      "code": "SHIPMENT_MATCH",
      "status": "WARNING",
      "reason": "AMBIGUOUS",
      "facts": {"candidate_count": "2"},
      "document_ids": [
        "00000000-0000-4000-8000-000000000007",
        "00000000-0000-4000-8000-000000000001",
        "00000000-0000-4000-8000-000000000002"
      ]
    }
  ]
}
```

Phản hồi mẫu khi `MOCK_MODE=true`, lưu `ambiguous.response.json` cùng thư mục. Java đọc hai fixture trực tiếp từ `../ai-service/tests/fixtures/b7` khi Maven chạy tại `backend`. Python so sánh cấu trúc sau parse, không phụ thuộc khoảng trắng hoặc thứ tự thuộc tính JSON.

```json
{
  "items": [
    {
      "key": "SHIPMENT_MATCH:0",
      "code": "SHIPMENT_MATCH",
      "status": "WARNING",
      "reason": "AMBIGUOUS",
      "source": "TEMPLATE",
      "action": "COMPARE_PARTIES",
      "text_vi": "Có nhiều hóa đơn cùng xếp hạng cao nhất nên chưa thể chọn một hóa đơn cho vận đơn này.",
      "text_en": "Several invoices share the highest rank, so no single invoice has been selected for this shipment.",
      "next_vi": "Đối chiếu bên gửi trên vận đơn với bên bán trên từng hóa đơn.",
      "next_en": "Compare the shipper on the bill of lading with the seller on each invoice.",
      "document_ids": [
        "00000000-0000-4000-8000-000000000007",
        "00000000-0000-4000-8000-000000000001",
        "00000000-0000-4000-8000-000000000002"
      ]
    }
  ]
}
```

**Ràng buộc hai đầu**

- `items` có 1–8 phần tử. Theo thứ tự check của báo cáo, tối đa một mục cho mỗi B3/B4/B6 và năm cho B5. `key` là `<code>:<i>` với i bắt đầu từ 0 trong từng check, sau khi chọn các dòng hiển thị. Duy nhất trong lô, không mang ý nghĩa định danh toàn hệ thống. B3/B4/B6 chỉ có `:0`. So khớp theo key, xuất lại thứ tự ban đầu.
- `code/status/reason` phải thỏa mục 5. Mỗi `facts` là object đóng, chỉ các trường quy định theo lý do. Mọi giá trị là chuỗi, kể cả số. Spring dùng `BigDecimal.toPlainString()`, không chuyển qua double. Số thập phân khớp `^-?(0|[1-9][0-9]{0,19})(\.[0-9]{1,12})?$`. Số đếm, số ngày là số nguyên không âm tối đa 10 chữ số. Không nhận NaN, Infinity, dạng mũ, chuỗi rỗng, dấu phân cách hàng nghìn. Giữ số 0. Chỉ `deviation_pct` được âm. Không tự gán 0 khi thiếu.
- `document_ids` là danh sách có thứ tự 0–6 UUID chuẩn viết thường, không trùng trong một mục. Chỉ gồm file đã lọc theo mục 5. Không có file thì `[]`. Một file có thể liên quan nhiều mục. Python không được thêm, bớt, đảo thứ tự hoặc dùng ID từ mục khác.
- Response bắt buộc đủ các trường mẫu. `source` nội bộ là `TEMPLATE` hoặc `GEMINI`. Khi có lỗi Gemini cần về thông điệp gốc, dùng biến thể `{"key":"SHIPMENT_MATCH:0","code":"SHIPMENT_MATCH","status":"WARNING","reason":"AMBIGUOUS","source":"BACKEND","document_ids":[…]}`, bỏ bốn trường lời văn và `action`. Khi đó Java dựng dự phòng theo mục 8. Không gửi chuỗi lỗi mô hình ra UI.
- Python dùng Pydantic v2 `extra="forbid"` cho mọi model B7, kiểu chuỗi nghiêm ngặt, validator danh sách, key, UUID và tổ hợp code/status/reason/facts. Không ép Boolean hoặc số JSON thành chuỗi. Body sai trả 422 và không gọi mô hình. Trên route mới chỉ trả vị trí trường và loại lỗi, không nhắc lại giá trị nhập. Giữ handler D3 và hành vi các route khác.
- `text_vi/text_en` dài 1–400 ký tự mỗi trường. `next_vi/next_en` dài 1–240 ký tự mỗi trường. Câu một dòng, đã trim, không URL, HTML, Markdown, ký tự điều khiển, UUID hay đường dẫn file. Chỉ tạo từ bảng mẫu và giá trị hợp lệ. Không đổi dấu phẩy cho số nội bộ. Quy tắc hiển thị ở mục 6.

### 4.2. Spring → trình duyệt

Response có hai trường bắt buộc. `report` chính là `ReconciliationReport` của lần POST, đủ `periodId, industry, status, passed, warnings, failed, skipped, checks, checkedAt` theo chế độ Jackson hiện hữu. `industry` và các trường nullable có thể bị bỏ khi null. Không thêm B7 vào `CheckResult` hay thay đổi GET. `explanations` là mảng nhóm theo `code`. Ví dụ dưới là **một phần tử** của mảng cho ca mơ hồ.

```json
{
  "code": "SHIPMENT_MATCH",
  "status": "WARNING",
  "totalCases": 1,
  "items": [
    {
      "key": "SHIPMENT_MATCH:0",
      "reason": "AMBIGUOUS",
      "source": "TEMPLATE",
      "textVi": "Có nhiều hóa đơn cùng xếp hạng cao nhất nên chưa thể chọn một hóa đơn cho vận đơn này.",
      "textEn": "Several invoices share the highest rank, so no single invoice has been selected for this shipment.",
      "nextVi": "Đối chiếu bên gửi trên vận đơn với bên bán trên từng hóa đơn.",
      "nextEn": "Compare the shipper on the bill of lading with the seller on each invoice.",
      "documents": [
        {"id":"00000000-0000-4000-8000-000000000007","role":"SHIPMENT","fileName":"VD-07.png"},
        {"id":"00000000-0000-4000-8000-000000000001","role":"CANDIDATE","fileName":"HD-01.png"},
        {"id":"00000000-0000-4000-8000-000000000002","role":"CANDIDATE","fileName":"HD-02.png"}
      ]
    }
  ]
}
```

`status` luôn lấy từ check. `totalCases` là số trường hợp trước khi giới hạn, xem mục 5. Mỗi nhóm có 1–5 mục. Mọi `documents` là mảng kể cả rỗng. Khi nguồn là `BACKEND`, lấy `textVi/textEn` từ thông điệp của check và bỏ `nextVi/nextEn`. Không trả `facts`, `action`, đường dẫn kho lưu file hoặc URL ký trong phần giải thích. Dữ liệu gốc của báo cáo giữ nguyên. Không trộn `activityIds` và `documentIds`.

Tạo fixture đầy đủ `frontend/src/test/fixtures/b7-ambiguous.json` bằng Jackson từ báo cáo hư cấu kèm nhóm trên, `periodId=00000000-0000-4000-8000-000000000099`, `checkedAt=2026-12-17T03:00:00Z`. Fixture rút gọn chỉ có một check B5, `industry=TEXTILE`, `warnings=1`, các bộ đếm khác bằng 0, `status=WARNING`, `expected=1`, `actual=0`. Dùng `activityIds=["00000000-0000-4000-8000-000000000107"]`, `documentIds` như request. Tạo `details` theo `ShipmentMatchCheck.report`, `shipments=1`, `matched=0`, `unmatched=1`, `weightTolerancePct=5`, `dateWindowDays=30`, `skippedNoWeight=0`, `pairs=[]`, `unmatchedShipmentIds` trùng danh sách activityIds của ca này, `unmatchedDetails` đúng một dòng `shipmentActivityId` đuôi 107, `shipmentDocumentId` đuôi 007, `reason=AMBIGUOUS`, `candidateCount=2`, `candidates` lần lượt có `materialDocumentId` đuôi 001/002 và `materialActivityId` đuôi 101/102. Giữ tiền tố `00000000-0000-4000-8000-000000000` cho mọi UUID rút gọn. Dùng `message="Có 1/1 vận đơn cần kiểm tra."`, `messageEn="1 of 1 bills of lading need review."`, không có `unit`. Test Java so JSON tree với file này sau khi cố định thời gian. Test React nhập chính file đó.

## 5. Cách Spring lấy dữ kiện và trích dẫn

### 5.1. Quy tắc chung

- Lập nhóm theo thứ tự `report.checks`, tối đa bốn nhóm. Nếu trùng code trong báo cáo, để cả các dòng code trùng hiển thị theo B8, không gắn B7 cho code đó. Không đánh số theo chỉ mục của toàn bộ report.
- Đọc `details` trong bộ nhớ Java. Kiểm tra kiểu thực tế `Number`, `UUID`, `List<?>`, `Map<?,?>` và null. Đọc `BigDecimal` trực tiếp, số nguyên qua `BigDecimal.valueOf`. Chấp nhận UUID dạng chuẩn khi đọc fixture JSON. Không ép `Map<String, Object>` mù, không đổi null thành chuỗi `"null"`.
- `SKIPPED` của mọi code tạo một mục `reason=SKIPPED`, `facts={}`, không dẫn file. Giữ nguyên thông điệp B8 ở summary để biết thiếu gì. Không suy diễn AI hỏng hoặc người dùng thiếu hóa đơn. Các nhóm không phải B5 và nhóm SKIPPED có `totalCases=1`.
- Các trường ghi ở bảng bên dưới và đoạn chi tiết B6 là **đủ và duy nhất**. Thiếu trường bắt buộc, sai đơn vị, trạng thái hoặc dữ kiện mâu thuẫn thì dùng `BACKEND` cho nhóm đó, lý do công khai `UNAVAILABLE`, không gửi mục sai đến Python. Không để một nhóm hỏng làm mất nhóm khác. Với B5 hỏng cấu trúc toàn nhóm, không suy luận quan hệ từ danh sách file phẳng.
- Chỉ gửi các trường đã liệt kê. Tuyệt đối không dùng `details.toString()`, toàn bộ entity, `metadata`, `inputKgByMaterial`, thông điệp tự do hoặc dữ liệu biểu mẫu làm prompt.

### 5.2. Ánh xạ các dòng có kết quả

| Check | Trạng thái và reason B7 | `facts` từ kết quả backend |
|---|---|---|
| B3 `MASS_BALANCE` | `PASSED/WARNING/FAILED` → `MASS` | `actual_kg=actual`, `expected_kg=expected`, `deviation_pct=details.deviationPct`. Yêu cầu unit `kg`. `expected` đã tính hao hụt, không lấy `outputKg` thay thế. |
| B4 `ENERGY_INTENSITY` | `PASSED/WARNING/FAILED` → `ENERGY` | `actual_kwh_t=actual`, `norm_min=details.normMin`, `norm_max=details.normMax`. Yêu cầu unit `kWh/t` và min ≤ max. `expected` chỉ là định mức điển hình. Không kết luận cao/thấp dựa trên số đã làm tròn. |
| B5 `SHIPMENT_MATCH` | `PASSED` → `CONTEXT_MATCH` hoặc `NUMERIC_MATCH` lấy đúng `pairs[i].reason` | `weight_deviation_pct=weightDeviationPct`, `days_apart=daysApart` của cùng cặp. Không tự suy ra hai bên gửi giống nhau chỉ vì `CONTEXT_MATCH`. |
| B5 `SHIPMENT_MATCH` | `WARNING` → đúng một trong sáu reason cảnh báo tại mục 6 | `candidate_count=unmatchedDetails[i].candidateCount`. Số ứng viên ban đầu **khác** số ứng viên đồng hạng, số liên kết hoặc số còn dùng được. Không viết “có X hóa đơn đồng hạng” từ trường này. |
| B6 `PERIOD_CONTINUITY` | `PASSED` → `CONTINUOUS`, `WARNING` → `MONTH_REVIEW`, `FAILED` → `DUPLICATES` | `months_checked=details.monthsChecked`, `duplicate_groups` là số nhóm trong `details.duplicateGroups`, `missing` và `multiple` lấy từ hai mảng tháng bên dưới. Đây là các phép đếm để trình bày, không tính lại kết quả. |

**B6.** `missingElectricityMonths` → `missing`, `monthsWithSeveralElectricityBills` → `multiple`. Với mỗi mảng, giữ thứ tự backend, xác thực từng phần tử là tháng thật `YYYY-MM` (01–12), lấy tối đa ba phần tử đầu nối bằng `, `, mảng rỗng cho chuỗi rỗng. Thêm hai trường số đếm `missing_count` và `multiple_count` là kích thước đầy đủ. Python kiểm tra số tháng có trong chuỗi đúng bằng min(đếm, 3). `duplicateGroups` là danh sách **ID hoạt động** theo nhóm, không phải ID chứng từ. Không chuyển các ID này sang FastAPI. `PASSED` cần ba số đếm vấn đề đều bằng 0. `WARNING` cần số nhóm trùng bằng 0 và ít nhất một danh sách tháng có dữ liệu. `FAILED` cần từ một nhóm trùng trở lên, vẫn nêu cả các tháng thiếu/nhiều hóa đơn nếu có. `monthsChecked=0` hợp lệ, không nói đã có đủ hóa đơn cho cả kỳ. Không tự xác định tháng theo đồng hồ máy khách.

**B5.** Đọc `shipments, matched, unmatched, skippedNoWeight, pairs, unmatchedDetails`. Kiểm tra không âm, `matched + unmatched = shipments`, kích thước hai danh sách lần lượt bằng `matched` và `unmatched`. `PASSED` phải có cặp và `unmatched=0`. `WARNING` phải có ít nhất một dòng chưa ghép. B5 hiện không tạo `FAILED`. Khi `WARNING`, chỉ giải thích từng dòng chưa ghép theo `unmatchedDetails`, kể cả khi còn cặp đã ghép trong cùng kỳ. Khi `PASSED`, dùng `pairs`. Giữ thứ tự B5, lấy năm dòng đầu, `totalCases` bằng kích thước danh sách được chọn trước khi lấy năm dòng. Không nhóm bằng số vận đơn tự suy ra. `skippedNoWeight` không cộng vào `shipments`. Nếu lớn hơn 0, UI dùng giá trị gốc trong `details` để thêm ghi chú theo mục 9, kể cả khi check `SKIPPED`.

**Các ràng buộc B5.** `NO_ELIGIBLE_CANDIDATE` có count 0. `AMBIGUOUS` có count ≥ 2 và danh sách `candidates` tối thiểu hai dòng, dù file có thể null. `TOO_MANY_CANDIDATES` có count > 32 theo `BATCH_LIMIT` hiện tại. `ALREADY_USED`, `CONFLICTING_EVIDENCE`, `EVIDENCE_UNAVAILABLE` có count ≥ 1. Không tự áp lại ngưỡng khối lượng hoặc ngày. Không gọi lại `/ai/match-shipments` từ B7.

### 5.3. Danh sách file được phép mở

1. Tạo danh sách đề xuất riêng cho từng mục. B3/B4/B6 lấy `check.documentIds` riêng của check đó, sắp theo UUID dạng chuỗi tăng dần, gán `RELATED`. B6 thiếu tháng nhưng không có file là bình thường. Không gán nhãn một hóa đơn là “nhập trùng” chỉ từ danh sách chung.
2. B5 dùng đúng `shipmentDocumentId` của dòng với role `SHIPMENT`. Nếu là cặp đã chọn, thêm `materialDocumentId` cùng dòng với role `MATCHED`. Nếu là cảnh báo, chỉ thêm `candidates[].materialDocumentId` cùng dòng với role `CANDIDATE` theo thứ tự gốc. Riêng `NO_ELIGIBLE_CANDIDATE` không thêm hóa đơn. Không truy ngược bằng `shipmentActivityId`, `materialActivityId` hay `unmatchedShipmentIds`. Thiếu file vận đơn vẫn có thể dẫn hóa đơn hợp lệ cùng dòng.
3. Bỏ null, ID sai định dạng, ID không có trong `check.documentIds` hiện tại, loại trùng giữ lần đầu. Giới hạn trước truy vấn ở 6 ID mỗi dòng B3/B4/B6 và 1 vận đơn + 5 hóa đơn cho mỗi dòng B5. Không bù bằng ID từ check khác. Tổng truy vấn tối đa 48 ID duy nhất.
4. Gom UUID và chạy **một** truy vấn projection tại `DocumentRepository` nếu có ID. Chọn `id, fileName, docType` với điều kiện `organizationId` hiện tại, `periodId` đang xem, `facilityId` của kỳ, `status=ENTERED` và `id in :ids`. Không tải blob hay `aiExtraction`. So lại loại `BILL_OF_LADING` cho SHIPMENT, `MATERIAL_INVOICE` cho MATCHED/CANDIDATE và B3, `ELECTRICITY_BILL` cho B4. B6 cho mọi loại đã nhập. Lọc mất file nào thì bỏ đúng file ấy. Khôi phục thứ tự đề xuất, không dựa thứ tự SQL.
5. Giữ bản đồ `key → [(id, role, fileName)]` ở Java trong request. Chỉ chuyển ID đã lọc cho FastAPI. Tên hiển thị lấy phần cuối sau dấu / hoặc \, loại ký tự điều khiển và ký tự điều hướng hai chiều, trim, cắt sau 120 code point. Nếu trống thì bỏ `fileName` và dùng nhãn đánh số ở UI. Không dùng tên để dựng URL, không thêm dữ liệu nhạy cảm vào log. Không cấp quyền mới bằng việc biết UUID.
6. Nếu query projection lỗi, không gọi B7 với danh sách chưa kiểm chứng. Trả các nhóm `BACKEND` không có trích dẫn mới. Giữ GET và các liên kết B8 có sẵn theo quyền hiện tại. Truy vấn lỗi không làm lộ SQL hoặc thông tin tổ chức khác.

## 6. Từ điển câu đã duyệt

Đặt hằng song ngữ trong `ai-service/app/services/reconciliation_templates.py` và hàm thuần `render_item(item, action, source)`. Phần sự kiện luôn do code dựng. Mỗi hàng liệt kê các mã hành động được phép, **mã đầu là mặc định**. Kết quả đạt hoặc bỏ qua chỉ có một hành động thì dùng TEMPLATE, không gọi Gemini riêng cho dòng đó. Các tên trong ngoặc nhọn là biến từ `facts`, không in ngoặc ra UI.

**Số.** Không thêm phân cách hàng nghìn, không làm tròn, không đổi đơn vị, không đổi sang float. Từ chuỗi thập phân ban đầu bỏ các số 0 tận cùng phần lẻ và dấu chấm thừa, chuẩn hóa âm 0 thành 0. VI đổi dấu thập phân sang phẩy, EN dùng chấm. Giữ dấu âm của độ lệch B3. Tháng giữ `YYYY-MM`. Không tự thêm phần trăm, thời gian hay số tiền ngoài các ô ghi dưới đây.

| Reason | Câu VI | Câu EN | Hành động hợp lệ |
|---|---|---|---|
| MASS | Lượng nguyên liệu mua vào là {actual_kg} kg. Mức dự kiến theo sản lượng và hao hụt là {expected_kg} kg. Độ lệch là {deviation_pct}%. | Purchased materials total {actual_kg} kg. The expected input based on output and loss is {expected_kg} kg. The deviation is {deviation_pct}%. | PASSED dùng DONE. Còn lại CHECK_MATERIAL, CHECK_OUTPUT. |
| ENERGY | Mức điện tiêu thụ là {actual_kwh_t} kWh/tấn. Khoảng định mức là {norm_min}–{norm_max} kWh/tấn. | Electricity use is {actual_kwh_t} kWh/t. The reference range is {norm_min}–{norm_max} kWh/t. | PASSED dùng DONE. Còn lại CHECK_ELECTRICITY, CHECK_OUTPUT. |
| CONTEXT_MATCH | Vận đơn và hóa đơn khớp theo số liệu và có thêm bằng chứng về bên giao dịch hoặc nhóm hàng. | The shipment and invoice match numerically, with additional evidence from the parties or cargo group. | DONE |
| NUMERIC_MATCH | Vận đơn và hóa đơn được ghép theo khối lượng và ngày chứng từ. | The shipment and invoice were paired using weight and document dates. | DONE |
| NO_ELIGIBLE_CANDIDATE | Chưa tìm thấy hóa đơn nguyên liệu đáp ứng điều kiện ghép với vận đơn này. | No material invoice met the matching criteria for this shipment. | CHECK_WEIGHT_DATE, CHECK_MATERIAL |
| ALREADY_USED | Các hóa đơn phù hợp đã được ghép với vận đơn khác. | The matching invoices have already been paired with other shipments. | CHECK_ALLOCATION, CHECK_WEIGHT_DATE |
| TOO_MANY_CANDIDATES | Số hóa đơn phù hợp ban đầu vượt giới hạn so sánh tự động. | The initial number of eligible invoices exceeds the automatic comparison limit. | CHECK_WEIGHT_DATE, COMPARE_PARTIES |
| EVIDENCE_UNAVAILABLE | Chưa có kết quả so sánh đáng tin cậy về bên giao dịch hoặc nhóm hàng. | A reliable comparison of the parties or cargo group is unavailable. | RETRY_COMPARE, COMPARE_PARTIES |
| CONFLICTING_EVIDENCE | Thông tin bên giao dịch hoặc nhóm hàng mâu thuẫn ở các hóa đơn còn có thể ghép. | The remaining invoices have conflicting party or cargo information. | COMPARE_PARTIES, CHECK_CARGO |
| AMBIGUOUS | Có nhiều hóa đơn cùng xếp hạng cao nhất nên chưa thể chọn một hóa đơn cho vận đơn này. | Several invoices share the highest rank, so no single invoice has been selected for this shipment. | COMPARE_PARTIES, CHECK_CARGO |
| CONTINUOUS | Số tháng đã kiểm tra là {months_checked}. Chưa phát hiện khoảng trống hoặc dữ liệu trùng trong phần đã kiểm tra. | Months checked — {months_checked}. No gaps or duplicate records were found within the checked scope. | DONE |
| MONTH_REVIEW | Ghép câu VI về tháng theo quy tắc dưới bảng. | Ghép câu EN tương ứng theo quy tắc dưới bảng. | Nếu chỉ thiếu dùng CHECK_MISSING. Nếu chỉ nhiều dùng CHECK_METERS. Nếu cả hai cho phép CHECK_MISSING, CHECK_METERS. |
| DUPLICATES | Số nhóm hoạt động trùng loại, ngày và số lượng là {duplicate_groups}. | Groups of activity records with the same type, date and quantity — {duplicate_groups}. | CHECK_DUPLICATES, CHECK_SOURCE |
| SKIPPED | Chưa đủ dữ liệu để kết luận. | There is insufficient information to reach a conclusion for this check. | B3 INPUT_MASS, B4 INPUT_ENERGY, B5 INPUT_SHIPMENT, B6 INPUT_PERIOD. |

Quy tắc nối câu, cách nhau đúng một dấu cách.

- Cả hai lý do B5 đã ghép nối thêm “Độ lệch khối lượng là {weight_deviation_pct}%. Số ngày chênh lệch là {days_apart}.” / “Weight deviation is {weight_deviation_pct}%. Days between documents — {days_apart}.” Đây là độ lệch tuyệt đối.
- `MONTH_REVIEW` chỉ dùng các câu tháng có số đếm dương. `DUPLICATES` nối các câu tháng sau câu nhóm trùng. Theo thứ tự thiếu rồi nhiều. Thiếu dùng “Chưa thấy hóa đơn điện cho các tháng sau — {missing}.” / “Electricity bills are missing for the following months — {missing}.” Nhiều dùng “Có nhiều hóa đơn điện khác nhau trong các tháng sau — {multiple}.” / “Several distinct electricity bills were found for these months — {multiple}.” Nếu đếm > 3, nối `, …` ngay sau danh sách tương ứng, trước dấu chấm. Không nói nhiều hóa đơn đồng nghĩa nhập trùng.
- Với `SKIPPED`, nguyên nhân cụ thể ở `message/messageEn` gốc luôn hiện. Không gọi là đạt. Nếu có `skippedNoWeight` thì áp dụng ghi chú UI mục 9.

| Action | `next_vi` | `next_en` |
|---|---|---|
| DONE | Mục này chưa cần xử lý thêm. | No further action is required for this check. |
| CHECK_MATERIAL | Đối chiếu hóa đơn nguyên liệu với lượng nhập kho và tồn kho trong kỳ. | Compare material invoices with receipts and inventory for the period. |
| CHECK_OUTPUT | Kiểm tra sản lượng đã khai và đơn vị khối lượng. | Review the reported output and its unit of mass. |
| CHECK_ELECTRICITY | Kiểm tra số điện và khoảng thời gian trên từng hóa đơn điện. | Review consumption and billing dates on each electricity bill. |
| CHECK_WEIGHT_DATE | Đối chiếu khối lượng và ngày giao hàng với hóa đơn nguyên liệu. | Compare weight and delivery dates with the material invoices. |
| CHECK_ALLOCATION | Kiểm tra xem lô hàng có được chia cho nhiều vận đơn hay không. | Check whether the shipment was split across bills of lading. |
| COMPARE_PARTIES | Đối chiếu bên gửi trên vận đơn với bên bán trên từng hóa đơn. | Compare the shipper on the bill of lading with the seller on each invoice. |
| RETRY_COMPARE | Thử kiểm tra lại rồi đối chiếu thủ công nếu vẫn thiếu kết quả. | Run the check again and compare manually if the result is still unavailable. |
| CHECK_CARGO | So sánh nhóm hàng trên vận đơn với nguyên liệu ghi trên hóa đơn. | Compare the cargo group with the material listed on the invoice. |
| CHECK_MISSING | Kiểm tra hóa đơn điện của các tháng còn thiếu và kỳ ghi nhận. | Review the missing months’ bills and their reporting periods. |
| CHECK_METERS | Xác nhận có nhiều đồng hồ hoặc kỳ thanh toán khác nhau hay không. | Check whether there are multiple meters or billing periods. |
| CHECK_DUPLICATES | Mở các hoạt động liên quan và đối chiếu loại, ngày, số lượng. | Open the related activities and compare type, date and quantity. |
| CHECK_SOURCE | So sánh từng bản ghi với chứng từ gốc trước khi điều chỉnh. | Compare each record with its source document before making changes. |
| INPUT_MASS | Kiểm tra hóa đơn nguyên liệu, sản lượng theo khối lượng và định mức hao hụt. | Review material invoices, output by mass and the material loss rate. |
| INPUT_ENERGY | Kiểm tra hóa đơn điện, sản lượng theo khối lượng và định mức điện. | Review electricity bills, output by mass and the electricity norm. |
| INPUT_SHIPMENT | Kiểm tra vận đơn đầu vào và trường khối lượng hàng. | Review inbound bills of lading and their cargo weights. |
| INPUT_PERIOD | Kiểm tra dữ liệu hoạt động đã nhập cho kỳ này. | Review the activity records entered for this period. |

## 7. Lập trình Python theo thứ tự này

1. Trong `ai-service/app/schemas.py` thêm `ExplanationItemInput`, `ExplainReconciliationRequest`, `RenderedExplanation`, `BackendExplanation`, `ExplainReconciliationResponse` và kiểu lựa chọn riêng `ExplanationChoices`. Response item dùng union phân biệt bằng `source`. Khai báo tập code, status, reason và action bằng `Literal` hoặc enum chuỗi. Dùng model validator cho quy tắc mục 4–5. Tách logic render khỏi model để tránh import vòng. Với schema gọi Gemini, dùng model chỉ khai báo hai trường slot/action và model bao items. Nếu SDK không nhận `additionalProperties`, chỉ dùng model giản lược đó cho `response_schema`. Luôn kiểm tra lại JSON thô bằng model B7 chặt chẽ trước khi dùng.
2. Trong `app/services/reconciliation_templates.py` viết `allowed_actions(item)` trả tuple đúng thứ tự mục 6 và `render_item`. Viết test mẫu cố định trước. Không gọi mạng ở module này. Không cho dữ liệu đầu vào ghi đè chuỗi mẫu.
3. Trong `app/services/reconciliation_explanation.py` viết `explain_reconciliation(req)`. Tạo trước tất cả mục TEMPLATE mặc định. Nếu `settings.mock_mode`, thiếu `settings.gemini_api_key.strip()` hoặc không có dòng nào có hai hành động, trả ngay, số lần gọi Gemini bằng 0. Hai trường hợp đầu là chế độ câu mẫu dự kiến.
4. Với những dòng có hai lựa chọn, đánh mã tạm `I0`, `I1`… theo thứ tự các dòng được gửi. Không dùng UUID hoặc `key` thật trong prompt. Chỉ gửi `slot, code, status, reason, signals, choices`. `signals` là tập tín hiệu rời rạc dưới đây, `choices` gồm mã hành động và câu VI trong từ điển. Dùng `json.dumps(..., ensure_ascii=False, sort_keys=True)`. Không đưa `document_ids`, số liệu thô, mốc tháng hay văn bản lấy từ người nhập vào Gemini.
   - B3 dùng `INPUT_ABOVE`, `INPUT_BELOW` hoặc `DISPLAY_EQUAL` theo dấu `deviation_pct`.
   - B4 dùng `DISPLAY_ABOVE`, `DISPLAY_BELOW` hoặc `DISPLAY_IN_RANGE` khi so `actual_kwh_t` với hai biên bằng Decimal. Đây chỉ là tín hiệu chọn bước kiểm tra tiếp, cấm thay đổi kết luận kể cả khi số làm tròn trông như nằm trong khoảng.
   - B5 dùng một trong `ZERO_CANDIDATES`, `ONE_CANDIDATE`, `MANY_CANDIDATES` theo count. Thêm `HAS_REFERENCES` nếu có ID được phép dẫn. Không gửi số lượng file.
   - B6 thêm `HAS_DUPLICATES`, `HAS_MISSING`, `HAS_MULTIPLE` tương ứng với số đếm dương. Chỉ khi cả hai loại tháng đều có, thêm `MORE_MISSING`, `MORE_MULTIPLE` hoặc `EQUAL_MONTH_COUNTS`.
5. Dùng nguyên văn chỉ dẫn này, nối một ký tự xuống dòng và JSON `{"items":[…]}`. Dạng một dòng gửi đi là `{"slot":"I0","code":"SHIPMENT_MATCH","status":"WARNING","reason":"AMBIGUOUS","signals":["MANY_CANDIDATES","HAS_REFERENCES"],"choices":[{"action":"COMPARE_PARTIES","label":"Đối chiếu bên gửi trên vận đơn với bên bán trên từng hóa đơn."},{"action":"CHECK_CARGO","label":"So sánh nhóm hàng trên vận đơn với nguyên liệu ghi trên hóa đơn."}]}`.

```text
Bạn hỗ trợ người kiểm tra hồ sơ phát thải. Hãy chọn bước kiểm tra tiếp theo hữu ích nhất để giải thích và xử lý từng kết quả đã được backend xác định. Chỉ chọn một action có trong choices của chính slot đó. Ưu tiên kiểm tra có chứng từ đối chiếu được, ưu tiên nhóm tháng có nhiều vấn đề hơn khi cả hai nhóm cùng có dữ liệu. Nếu không đủ căn cứ phân biệt, chọn action đầu tiên. Không quyết định lại trạng thái, không tạo nguyên nhân, mã chứng từ, con số hoặc văn bản tự do. Trả đúng một lần mỗi slot theo JSON schema.
```

6. Schema gửi Gemini chỉ gồm `{"items":[{"slot":"I0","action":"COMPARE_PARTIES"}]}`. Dùng model đơn giản chỉ có strings và list cho structured output. Đọc lại JSON **thô** trong `response.text`, kiểm tra đúng tập khóa, không cho trường thừa, slot lạ, thiếu/trùng, action lạ hoặc action chỉ hợp lệ cho dòng khác. Giải mã bằng `json.loads` với `object_pairs_hook` từ chối khóa lặp, sau đó validate. Không tin `response.parsed` đã loại trường thừa. Ghép theo slot. Nếu toàn lô lựa chọn hợp lệ, dựng lại các dòng này bằng `render_item` với nguồn GEMINI và action đã chọn. Mọi số, file, lý do và câu sự kiện vẫn do code kiểm soát. UI ghi rõ AI chọn bước kiểm tra. Không tuyên bố Gemini tự tính số hoặc tự ghép hóa đơn.
7. Nếu phản hồi Gemini hỏng, timeout, 429, không có text, gợi ý thêm ID/trạng thái/số, từ chối hoặc lỗi mạng thì **toàn bộ các slot gửi Gemini** trả biến thể BACKEND, các dòng một action còn nguyên TEMPLATE. Không tự retry hay đợi cooldown. Không trả 500 chỉ vì Gemini lỗi.
8. Thêm hàm `generate_explanation_choices` trong `app/gemini_client.py`. Dùng SDK `google.genai` hiện có, `_get_client()`, `settings.gemini_model`, `GenerateContentConfig` với `temperature=0`, `response_mime_type="application/json"`, `response_schema=ExplanationChoices`, `http_options=types.HttpOptions(timeout=4000, retry_options=types.HttpRetryOptions(attempts=1))`. Timeout SDK tính bằng mili giây. Dùng config riêng theo lần gọi. Không sửa client toàn cục. Không gọi `generate_structured(retries=0)` cho B7 vì hàm hiện tại vẫn sleep khi lỗi cuối. Không thêm sleep hoặc luồng chạy nền bỏ mặc. Dùng `usage.record` đúng một lần cho mỗi lần thực sự gọi, operation `B7_RECONCILIATION`, thời gian đo bằng monotonic, giữ usage token khi có. Nếu lỗi chỉ ghi mã `TIMEOUT`, `PROVIDER_ERROR` hoặc `INVALID_CHOICE` cùng request ID từ middleware. Không log nội dung prompt, exception thô hoặc key.
9. Trong `app/main.py` đăng ký `@app.post("/ai/explain-reconciliation", response_model=ExplainReconciliationResponse)` với hàm đồng bộ `def explain_reconciliation(...)` như B5. Mở rộng handler `RequestValidationError` hiện có bằng một nhánh riêng cho B7, không đăng ký handler chồng lên. Không thêm route vào `AiController` hay proxy trực tiếp trình duyệt → Python. Dịch vụ này ở mạng nội bộ như B5. Khi thử trên máy chỉ bind loopback.
10. Viết `ai-service/tests/test_reconciliation_explanation.py`, `test_reconciliation_templates.py` và hai fixture mục 4. Test tự động khóa mọi đường gọi Gemini thật bằng monkeypatch. Không đọc key từ `.env` để chạy test. Kịch bản nhà cung cấp thật chạy thủ công riêng theo mục 12.

## 8. Lập trình Spring Boot

Mọi đường dẫn Java dưới `backend/src/main/java/com/ecotrace/`. Dùng Java 21, constructor injection, records, Jackson có sẵn. Không cập nhật pom hay Maven Wrapper.

| File | Việc làm |
|---|---|
| `ai/dto/AiDtos.java` | Thêm `ExplainReconciliationRequest`, `ExplanationInput`, `ExplainReconciliationResponse`, `ExplanationOutput` cho đường nội bộ. `@JsonProperty` cho `document_ids, text_vi, text_en, next_vi, next_en`. Dùng `Map<String,String>` cho facts. Không đưa tên file vào DTO này. |
| `document/DocumentRepository.java` | Thêm interface projection `ExplanationDocumentView` và query `findExplanationDocuments` có các điều kiện mục 5.3. Không dùng `findAllById` rồi mới lọc quyền. |
| `reconciliation/ExplanationDtos.java` mới | Định nghĩa record public `ExplainedReport(report, explanations)`, `ExplanationGroup(code, status, totalCases, items)`, `ExplanationItem(key, reason, source, textVi, textEn, nextVi, nextEn, documents)`, `DocumentReference(id, role, fileName)`, enum source và role. |
| `reconciliation/ExplanationEvidence.java` mới | Class thuần dựng nhóm, đọc dữ kiện, chọn file trước/sau tra cứu và tạo `ExplanationInput`. Giữ `CheckResult` gốc và map theo key ở Java để tạo fallback. Tách các hàm private theo B3/B4/B5/B6. |
| `reconciliation/ReconciliationExplanationClient.java` mới | Client nội bộ độc lập theo mẫu [ShipmentMatchClient](../backend/src/main/java/com/ecotrace/reconciliation/ShipmentMatchClient.java). Dùng URL, enabled của `AiServiceProperties`. Kết nối 1 giây, đọc 6 giây, không retry. |
| `reconciliation/ReconciliationExplanationService.java` mới | Điều phối một lần kiểm tra, lọc file, gọi Python, kiểm lại response, ghép envelope. Không gắn `@Transactional` cho cả phương thức. Không giữ transaction qua cuộc gọi B7. |
| `reconciliation/ReconciliationController.java` | Thêm dependency service và `@PostMapping("/reconciliation/explain")` với `@RequestParam UUID periodId`. Giữ nguyên chữ ký và kết quả hai GET hiện tại. Trả `Cache-Control: no-store` cho POST. |

### 8.1. Xác thực và xử lý lỗi

- Chỉ cho phiên đã xác thực có quyền đọc B8 với kỳ thuộc tổ chức của mình, kể cả người xem và kỳ đã khóa. Dùng đúng `TenantContext.organizationId()` và `organizationService.requirePeriod(periodId)`. Không dùng `requireOpenPeriod`. Không dùng tổ chức hay ID file do client chọn. Kiểm tra quyền trước mọi lệnh đọc hoạt động hay gọi AI.
- Không token trả 401. Thiếu hoặc sai UUID trả 400. Kỳ không tồn tại hoặc thuộc tổ chức khác trả 404 theo `requirePeriod`. POST chỉ nhận một query param `periodId` duy nhất. Dùng `HttpServletRequest.getParameterMap()` để chặn query thừa hoặc lặp, `@RequestBody(required=false) byte[]` để chặn mọi body khác rỗng với 400. Client dùng URL encode và không gửi body. Không ghi log body bị từ chối.
- Gọi `run` xong mới vào khối dự phòng của B7. Không bọc `requirePeriod` hay `run` trong catch dự phòng. Không gán `PASSED` hay `SKIPPED` cho lỗi giải thích. Nếu không có check thuộc phạm vi, `explanations=[]`, không gọi Python.
- Cờ `app.ai-service.enabled=false`, client lỗi, timeout, HTTP khác 2xx, 422, phản hồi rỗng, JSON hỏng hoặc không đọc được → các mục đã chuẩn bị dùng BACKEND. B7 không thử lại trong cùng request. Giữ nguyên lỗi B5/M2 được ghi trong báo cáo.
- Đọc JSON phản hồi bằng Jackson cho riêng client. Kiểm tra object và tên trường thô trước khi map để chặn trường lạ, number/boolean bị ép thành chuỗi. Bật phát hiện khóa JSON trùng ở reader riêng. Nếu sai tập key, key lạ, thiếu hoặc lặp, trả BACKEND cho toàn lô gửi Python. Nếu cùng tập key và chỉ một mục sai, thay riêng mục đó. Response đảo thứ tự vẫn ghép đúng theo key.
- Với mỗi mục, so `code/status/reason` và danh sách UUID cả thứ tự với bản gốc. Nguồn hợp lệ theo mục 4, action phải có trong danh sách của mục 6. TEMPLATE chỉ được dùng action đầu. GEMINI phải có hai lựa chọn. BACKEND không nhận action hay câu tự do. Kiểm tra giới hạn độ dài, ký tự, không URL/HTML. Không dùng bất kỳ ID hoặc status mới nào do AI trả để dựng báo cáo.
- Kiểm chứng số bằng so **danh sách có thứ tự**, không dùng kiểm tra chuỗi con. B3 lần lượt actual, expected, deviation. B4 lần lượt actual, min, max. B5 PASSED lần lượt deviation, days. B5 WARNING, SKIPPED và mọi next không có số. B6 CONTINUOUS chỉ months_checked, DUPLICATES bắt đầu bằng duplicate_groups, sau đó với DUPLICATES và MONTH_REVIEW lần lượt là các tháng missing rồi multiple. Tách tháng trước số bằng mẫu `[0-9]{4}-[0-9]{2}|-?[0-9]+(?:[.,][0-9]+)?`. So token đúng dạng hiển thị mục 6, gồm dấu âm và dấu thập phân của từng ngôn ngữ. Chuỗi khoảng B4 dùng dấu gạch `–` chứ không phải dấu âm. Không đối chiếu lại số của lời gốc B8 bằng quy tắc này.
- Khi BACKEND, trả một mục duy nhất cho nhóm, `key=<code>:0`, `reason=UNAVAILABLE`, `totalCases=1`, `documents=[]` nếu cả nhóm không dựng được đầu vào. Nếu đã dựng được mục hợp lệ nhưng provider lỗi, giữ key, reason, totalCases và liên kết đã xác minh của đúng mục đó, dùng `message/messageEn` gốc cho `textVi/textEn`. Không đưa lý do kỹ thuật ra màn hình.
- Log gộp ở mức info gồm số mục từng nguồn, thời gian xử lý và mã lỗi kỹ thuật cố định khi có. Không log token, dữ liệu tài liệu, ID, câu AI, nội dung phản hồi hay stack trace có body. Không thay đổi cấu hình log toàn ứng dụng.

### 8.2. Luồng chuẩn để rà soát khi review

```text
xác thực → kiểm tra tham số → requirePeriod → run một lần
    → chọn đúng các check B3–B6
    → lập nhóm và đề xuất ID từ từng dòng
    → đối chiếu ID với documentIds và metadata PostgreSQL
    → gửi một batch hợp lệ sang FastAPI nếu có
    → kiểm tra key, lý do, trạng thái, số và ID
    → gắn tên file từ projection của Java
    → trả cùng report gốc và nhóm giải thích
```

## 9. Tích hợp React ở thẻ B8

### 9.1. File và trạng thái

- `frontend/src/types/domain.ts` thêm `ExplanationSource`, `DocumentReference`, `ExplanationItem`, `ExplanationGroup`, `ExplainedReport` như mục 4.2, thêm `ReconciliationView = ReconciliationReport & { explanations?: ExplanationGroup[] }` để quản lý dữ liệu hiển thị trong cache. Tên file và hai trường next là optional theo hợp đồng. Không đổi schema API tự sinh. Kiểm tra bằng `!= null` khi hiển thị số.
- `frontend/src/api/reconciliation.ts` giữ `report(periodId)` và thêm `explain(periodId: string, signal: AbortSignal)` dùng `api<ExplainedReport>` với URL `/reconciliation/explain?periodId=` nối `encodeURIComponent(periodId)`, `method: "POST"`, `signal`, không `json(body)`. `api/client.ts` đã có tiền tố `/api/v1` và xử lý phiên. Không fetch trực tiếp sang cổng 8001.
- `frontend/src/queries/useReconciliation.ts` dùng kiểu hiển thị `ReconciliationView` cho GET, giữ `keys.reconciliation(session,periodId)`. Mỗi GET thành công thay toàn bộ cache bằng report mới, xóa explanations cũ tự nhiên. Không gắn thêm key tiếng, không ghi vào localStorage.
- Tạo `frontend/src/queries/useReconciliationExplanation.ts` cho thao tác bấm. Dùng `useQueryClient`, `useRef` giữ bộ đếm lượt và AbortController, `useState` cho trạng thái đang chạy hoặc lỗi. Gọi API bằng event handler, không tạo POST trong useEffect. Không tự retry lỗi POST. Dùng `useIndustrySession()` và `industrySessionKey()` như mã hiện tại.
- Ràng buộc đồng thời như sau. Chỉ cho bấm khi GET đã thành công, có dữ liệu đúng kỳ, không stale do lỗi, không fetching, có ít nhất một code B7 và chưa có POST đang chạy. Chặn bấm đúp đồng bộ bằng ref. Ghi lại session, periodId, bộ đếm và `queryClient.getQueryState(key)?.dataUpdateCount` lúc bắt đầu. Khi đổi phiên, kỳ, unmount hoặc GET bắt đầu trong lúc POST đang chạy, hủy controller và tăng bộ đếm. Trong lúc POST chặn nút tải lại thủ công. Bỏ qua cả lỗi cũ, kể cả `NETWORK_ERROR` do api client bọc abort.
- Trước khi ghi cache kiểm tra lại bộ đếm, signal, phiên hiện tại, periodId, cache còn tồn tại, `dataUpdateCount` chưa đổi, query không invalidated, fetchStatus idle, `response.report.periodId` khớp. Sai thì bỏ phản hồi. Đồng bộ bằng **một** `queryClient.setQueryData<ReconciliationView>(key, {...response.report, explanations: response.explanations})`. Không ghép phản hồi với GET ban đầu. Không gọi `invalidateQueries` sau khi nhận vì GET tiếp theo sẽ xóa B7.
- Khi POST lỗi HTTP hoặc envelope sai, giữ báo cáo trước, hiện lỗi có thể thử lại. Nếu đang có giải thích cũ thuộc báo cáo trước, ẩn nó sau lỗi hoặc trong lần làm mới. Vẫn giữ B8. Đổi kỳ hay phiên phải xóa trạng thái pending và lỗi của kỳ cũ. Không hiển thị bất cứ dữ liệu nào của người đăng nhập trước.

### 9.2. Thành phần và nội dung

Sửa `frontend/src/pages/dashboard/ReconciliationCard.tsx`, thêm `ReconciliationExplanation.tsx` cùng thư mục. Tái sử dụng `Button`, `Link`, `details/summary` và kiểu thẻ hiện tại. Không thêm trang mới. Đừng sửa bốn chỗ gọi thẻ ở Dashboard. Đặt nút B7 cạnh nút tải lại, co xuống dòng trên màn hình nhỏ.

- Trong từng `details`, ngay sau summary, hiển thị nhóm có `code` và `status` trùng đúng check, với `key` duy nhất. Bỏ nhóm lạ, trùng hoặc khác trạng thái. Không mở toàn bộ thẻ tự động. Giữ số thực tế, số kỳ vọng, đơn vị, liên kết hoạt động, file gốc, cảnh báo thiếu dữ liệu, định mức và mốc `checkedAt` đang có. Không thêm lời giải thích cho M2.
- Mỗi mục hiển thị nhãn nguồn, câu sự kiện, việc nên làm và liên kết theo role. Dùng `i18n.language.startsWith("en")`. BACKEND chỉ hiện nhãn dự phòng và liên kết, tránh lặp câu gốc đã ở summary. Nếu có nhiều mục BACKEND trong một nhóm, hiện nhãn dự phòng một lần rồi các hàng liên kết riêng. Không hiện prompt, mã nội bộ hay lỗi SDK.
- Dùng `Link to={"/documents?documentId=" + encodeURIComponent(id)}`. Mỗi ID phải thuộc `check.documentIds` và đúng định dạng UUID. Nếu ID ngoài danh sách, bỏ liên kết. Không lấy URL từ câu giải thích. Tên file là text thường, cho phép xuống dòng với tên dài. Chỉ dùng fileName ở nhãn link, khi thiếu tên dùng i18n `reconciliation.document` với số thứ tự 1-based. Không dùng `dangerouslySetInnerHTML`. Các link B8 đến `/activities?activityId=…` vẫn là hoạt động, tuyệt đối không chuyển đổi giữa hai loại ID. Không mở trang nhập liệu cần quyền sửa.
- B8 vẫn có dãy liên kết tổng quát ở dưới. Khi B7 đã hiện file, tránh lặp lại ID đó trong dãy B8 bằng `Set` của các link thực sự hiển thị, giữ các file khác và thứ tự đánh số gốc. Nếu thiếu file trong mục thì không dựng link trống. Hiện `noFile` nếu mục không có link nào và không phải SKIPPED. Khi `totalCases > items.length` hiển thị `limited`. B5 đọc `skippedNoWeight` nếu là số nguyên > 0 thì hiển thị `noWeight` một lần cho nhóm.
- Tạo các khóa dưới `reconciliation.explanation` trong `frontend/src/i18n/vi.json` và `en.json`, không ghi đè các khóa cũ. Vùng chờ dùng `role="status"`, lỗi dùng `role="alert"`. Dùng `aria-busy` khi bận, giữ điều hướng bàn phím, không chỉ phân biệt nguồn bằng màu.

| Khóa | VI | EN |
|---|---|---|
| run | Kiểm tra lại và giải thích | Recheck and explain |
| loading | Đang kiểm tra lại và tạo giải thích… | Rechecking and preparing explanations… |
| error | Chưa lấy được giải thích mới. Hãy thử lại. | Could not load new explanations. Please try again. |
| title | Giải thích | Explanation |
| next | Việc nên làm | Next step |
| gemini | AI gợi ý bước kiểm tra | AI suggested the next step |
| template | Giải thích theo mẫu | Template explanation |
| backend | Đang dùng thông báo gốc của hệ thống. | Showing the original system message. |
| shipment | Vận đơn | Bill of lading |
| matched | Hóa đơn đã ghép | Matched invoice |
| candidate | Hóa đơn cần đối chiếu | Invoice to review |
| related | Chứng từ liên quan | Related document |
| noFile | Chưa có tệp liên kết cho mục này. | No file is linked to this item. |
| limited | Đang hiện {{shown}}/{{total}} trường hợp. | Showing {{shown}} of {{total}} cases. |
| noWeight | Số vận đơn bỏ qua do thiếu khối lượng hợp lệ là {{count}}. | Bills of lading skipped for missing or invalid weight — {{count}}. |

## 10. Kiểm thử bắt buộc

Mỗi hàng sau phải có assertion tự động cụ thể. Không sửa kỳ vọng test cũ để né lỗi. Tạo dữ liệu hư cấu, dùng thời gian cố định ở ca phụ thuộc tháng. Đo kết quả thực chạy, kể cả số bị skip.

### 10.1. Python

| Mã | Đầu vào | Phải chứng minh |
|---|---|---|
| P01 | Hai fixture JSON mục 4, mock bật và lần nữa khi mock tắt nhưng key trống | HTTP 200, khớp toàn bộ response chuẩn, số gọi Gemini bằng 0. |
| P02 | Ma trận B3/B4 với từng trạng thái PASSED, WARNING, FAILED và SKIPPED | Đúng cả VI/EN, không đổi status. B3 `actual_kg=950.00`, `expected_kg=1000.00`, `deviation_pct=-5.00` → 950, 1000, -5%. B4 `1250.50`, min 800, max 1200 → `1250,5` VI, `1250.5` EN. Không dùng normTypical thay biên. |
| P03 | Từng lý do B5 trong mục 6. Hai reason pass, sáu reason warning, SKIPPED | Đúng văn bản, action, danh sách ID. Số ngày 0, độ lệch 0, candidate_count 3 nhưng hai dòng đồng hạng. Không chèn số ứng viên vào câu. |
| P04 | B6 đủ, thiếu, nhiều, cả hai, trùng kèm thiếu, 4 tháng thiếu, 0 tháng, SKIPPED | Đúng thứ tự câu, giới hạn ba tháng, dấu rút gọn, không nhầm nhiều với trùng. |
| P05 | Lô tám mục gồm dòng một và hai lựa chọn, fake Gemini đảo slot, chọn action thứ hai hợp lệ | Đúng một lần gọi, trả theo thứ tự request, số và ID không đổi, chỉ slot gửi đi là GEMINI. Kiểm tra payload thực gửi SDK không UUID, tên file, số thô hay tháng. |
| P06 | JSON hỏng, thiếu/thừa/trùng slot, action của dòng khác, thêm `document_id`, `status`, `text`, errno, 429, timeout | Các slot yêu cầu Gemini thành BACKEND, các dòng khác giữ TEMPLATE, không sleep/retry, số đo K5 đúng một lần, lỗi không lộ nội dung. |
| P07 | Mảng 0/9, >5 dòng B5, ID trùng trong mục hoặc >6, UUID hỏng, sai key, reason không tương thích, tháng 13, số mũ, số dạng float JSON, trường lạ, chuỗi chèn chỉ dẫn | HTTP 422 trước provider, không echo giá trị, không ảnh hưởng route D3 và B5. |
| P08 | Toàn bộ action hợp lệ của từng reason, kể cả action thứ hai | So khớp từng cặp câu đã duyệt, không để biến chưa thay, không thêm chữ số. Test dùng expected độc lập, không lấy chính kết quả renderer làm đáp án. |

### 10.2. Java

Tạo dưới `backend/src/test/java/com/ecotrace/reconciliation/`. Dùng JUnit 5, AssertJ, Mockito của dự án. Test tích hợp kế thừa `PostgresIntegrationTestSupport`, dùng `@AutoConfigureMockMvc` và token thật của tài khoản hư cấu. Tham khảo [ReconciliationApiIT](../backend/src/test/java/com/ecotrace/reconciliation/ReconciliationApiIT.java) và [TenantIsolationIT](../backend/src/test/java/com/ecotrace/security/TenantIsolationIT.java). Không tắt filter bảo mật.

| File | Ca phải có |
|---|---|
| `ExplanationEvidenceTest.java` | Chạy mapper trên kết quả check thực lấy từ `Fixtures` của module, bổ sung fixture tay khi thiếu. B3 lấy đúng expected, B4 min/max, null so với 0, B6 các loại tháng, duplicateGroups chỉ đếm nhóm. B5 đủ 8 reason và skipped. Kiểm tra cấu trúc hỏng, thiếu doc, ID lặp, file cùng check khác cặp, file khác check, 6 vận đơn chưa ghép → hiện 5 và totalCases 6. |
| `ReconciliationExplanationClientTest.java` | Dùng HTTP server loopback JDK `HttpServer` trên cổng 0, bind `127.0.0.1` và dừng sau test. Kiểm tra POST đúng path, content type, request JSON đúng fixture Python, parse response tiếng Việt đầy đủ. 204, 422, 500, timeout, JSON hỏng, sai kiểu, trường lạ, disabled. Không gọi mạng ngoài. |
| `ReconciliationExplanationServiceTest.java` | Mock kiểm tra `run` đúng một lần, tối đa một query file và một gọi B7. So sánh JSON `report` trả ra với đầu vào trước decorate. Response đảo thứ tự, thiếu/lặp key, sai trạng thái, khác ID, thêm số 999, đổi dấu âm, đổi dấu thập phân, tháng lạ, HTML, action sai. Lỗi từng dòng không lan khi vẫn đủ key. Kiểm fixture công khai, fallback và chỉ có M2. |
| `ReconciliationExplanationIT.java` | Hai tổ chức, hai kỳ cùng tổ chức, kỳ đã khóa, quyền đọc, 401/400/404/200, từ chối body và query tùy ý. Dữ liệu projection gồm đúng file, sai org/kỳ/xưởng/loại, PENDING_ENTRY, REJECTED, không có file. Gắn spy/mock riêng client B7, chứng minh không gọi provider khi sai quyền, GET B8 và đường kiểm tra hộ chiếu gọi 0 lần B7. Báo cáo không thay đổi khi B7 outage. |
| Hồi quy | Chạy `ShipmentMatchCheckTest`, `ReconciliationScenariosTest`, `ReconciliationApiIT` và suite passport hiện có. So sánh trạng thái, bộ đếm và dữ liệu trước/sau khi bật B7 trên cùng fixture bất biến. Bỏ `checkedAt` khi so hai lần run riêng. Kiểm tra trước/sau các bảng hoạt động, tài liệu, kỳ, hộ chiếu không có ghi mới do B7. |

Kiểm thử thời gian riêng một lần bằng Python giả lập ngủ 8 giây cho đường B7, các check khác trả ngay. HTTP Java phải trả báo cáo dự phòng trong 8 giây kể từ lúc bắt đầu gọi B7 trên loopback. Không áp giới hạn này cho tổng thời gian các dịch vụ B5 và M2. Ghi số đo riêng trong báo cáo. Không hạ timeout toàn hệ thống để ép test qua.

### 10.3. React và trình duyệt

- `frontend/src/test/reconciliation-explanation.test.tsx` dùng fixture Java và React Testing Library. Kiểm chứng không POST khi mount/đổi tiếng, bấm kép chỉ một POST, giữ GET cũ, VI/EN thật, các nguồn, role liên kết, loại ID lạ, tên file chứa ký tự HTML chỉ hiển thị text, 0/thiếu file, giới hạn năm dòng, ghi chú thiếu cân nặng, M2 không có B7. Một lỗi POST không làm mất B8. Dùng `within` để phân biệt link từng dòng với link tổng quát.
- `frontend/src/test/reconciliation-explanation-query.test.tsx` dùng promise điều khiển thời điểm hoàn thành. A→B→A, đăng xuất và đăng nhập tổ chức khác, GET mới về trước POST, POST trả kỳ sai, GET lỗi khi còn cache, unmount giữa lúc đợi. Không hiển thị lời cũ, không ghi nhầm cache. Xác nhận cả trường hợp mock vẫn resolve dù abort.
- Giữ các test `reconciliation-card.test.tsx`, `reconciliation-pages.test.tsx`, `reconciliation-query.test.tsx`. Test HTTP qua fetch xác nhận phương thức, path, query, không body và token qua client hiện tại.
- `frontend/e2e/reconciliation-explanation.spec.ts` dùng Playwright Chromium. Có test mock tuyến HTTP trong trình duyệt và test live riêng, mở bằng `B7_LIVE=1`. Đặt `test.skip` theo biến chỉ trong ca live, `test.setTimeout(120_000)` cho live. Chạy 1366×768 và 375×812 bằng `page.setViewportSize` trong từng vòng lặp với context mới. Playwright project `mobile` hiện lọc tên spec khác, không trông chờ project đó tự chạy B7.
- Ca mock dùng fixture công khai, trả kết quả mới khác GET, kiểm tra nguồn, thông báo lỗi, thử lại, nhấn Enter mở details, Tab đến link, đổi EN không gọi POST, không tràn ngang. Ca live không chặn API bằng `page.route`. Lưu ảnh ngoài Git qua `test.info().outputPath` ở màn hình cảnh báo và lúc đã mở đúng tệp. Đếm request theo route, không in header hoặc body có token.

## 11. Dữ liệu minh họa và thao tác kiểm tra bằng tay

### 11.1. Tạo qua API thật trong Playwright

Tạo hàm `seedB7` trong `frontend/e2e/fixtures/b7.ts`, dùng `APIRequestContext` với base URL của Playwright. Dùng lại cách đăng ký, xác thực và khởi tạo context trong [optimizer-budget.spec.ts](../frontend/e2e/optimizer-budget.spec.ts), không sửa file D3. Mọi path sau đây có tiền tố `/api/v1`. Không gọi máy chủ production. Mọi bước tạo dữ liệu phải assert status thành công và lưu lại ID thực. Mỗi lần chạy tạo tổ chức mới và tài khoản hư cấu riêng.

1. `POST /auth/register` với `organizationName="B7 Test "+randomUUID()`, `fullName="Hoang B7 Test"`, email `b7-<uuid>@example.test`, mật khẩu ngẫu nhiên `"B7a!"+randomUUID()`. Giữ `accessToken` trong bộ nhớ, gửi Bearer cho các request sau. Dùng `PUT /organizations/me/industry-profile` với `{"industry":"TEXTILE","norms":[]}`.
2. `POST /facilities` với `{"name":"Xưởng sợi B7","country":"VN","gridRegion":"VN"}`. `POST /periods` với `facilityId` vừa tạo, `name="B7 tháng 03/2026"`, `startDate="2026-03-01"`, `endDate="2026-03-31"`. Dùng kỳ đã qua để B6 không phụ thuộc ngày tương lai. Không tạo sản lượng. Lấy GET, POST giải thích ngay lúc chưa có hoạt động để kiểm tra cả bốn SKIPPED.
3. Tạo bốn PNG khác nội dung bằng canvas trình duyệt 900×560, nền trắng chữ đen, ghi rõ “DỮ LIỆU THỬ”, tên file và các giá trị dưới đây. Trên ảnh VD-07 ghi bên gửi “Công ty TNHH An Phú”. Lượt đầu cố ý để trống trường này khi nhập để mô phỏng thiếu dữ liệu, lượt sau điền lại đúng theo ảnh. Dùng `canvas.toDataURL("image/png")` chuyển phần base64 thành Buffer. Không dùng cùng một ảnh đổi tên vì backend so SHA-256 và trả 409. Không cần tải ảnh thật hay chạy OCR cho B7.
4. Lần lượt `POST /documents` multipart với `periodId`, `docType`, `file={name,mimeType:"image/png",buffer}`. Sau mỗi lần upload, `PUT /documents/{id}/entry` với `{"docType":"…","data":{…},"acknowledgeWarnings":true}`. Dùng tên trường của [EntryMapper](../backend/src/main/java/com/ecotrace/entry/EntryMapper.java), không lấy tên từ record DTO cũ hoặc gửi `lines`. Kết quả dùng ID runtime, không dùng UUID fixture ở mục 4 thay thế.

| Tên tệp | docType | `data` khi lưu |
|---|---|---|
| HD-01.png | MATERIAL_INVOICE | `{"supplier":"CTY TNHH AN PHÚ","materialGroup":"COTTON","quantityKg":1250,"date":"2026-03-14"}` |
| HD-02.png | MATERIAL_INVOICE | `{"supplier":"Minh Long","materialGroup":"COTTON","quantityKg":1250,"date":"2026-03-14"}` |
| VD-07.png | BILL_OF_LADING | `{"bolNumber":"VD-07","mode":"ROAD","origin":"Đồng Nai","destination":"Bình Dương","weightKg":1250,"distanceKm":80,"date":"2026-03-15","shipperName":"","cargoGroup":"COTTON"}` |

5. Khi có hai hóa đơn nguyên liệu và vận đơn, thêm hóa đơn điện `EVN-03.png` với PNG riêng, `docType=ELECTRICITY_BILL`, `data={"supplierName":"Điện lực thử","startDate":"2026-03-01","endDate":"2026-03-31","totalKwh":1200}` qua cùng quy trình. Mục đích là loại cảnh báo thiếu tháng điện, vẫn thiếu sản lượng để thử SKIPPED. Kiểm tra `GET /documents?periodId=…` có bốn file ENTERED.
6. Dùng `page.addInitScript` ghi `ecotrace-auth` và `ecotrace-context` đúng cấu trúc Zustand của hàm `openPlan` trong test D3 với các ID vừa tạo. Đặt `lang=vi`. Chỉ trong browser context test, không ghi ra tệp `storageState`. Mở `/dashboard`, đợi GET xong. Kiểm tra các mốc ở bảng sau.
7. Lưu lại **chính** VD-07 qua `PUT /documents/{id}/entry`, gửi nguyên form và chỉ đổi `shipperName` thành `Công ty TNHH An Phú`. Dùng API trong test để sửa vì B7 không yêu cầu thêm trường vào form nhập liệu. Bấm nút B7 lại. Trong test live, lấy kết quả POST bằng `page.waitForResponse` đăng ký trước click. Dùng `within` ở Vitest và locator theo từng `details` ở Playwright. Với hai hóa đơn đồng hạng, so tập ID không phụ thuộc thứ tự UUID được sinh lúc chạy. Ở lượt sau khi bổ sung bên gửi, phải trích đúng hai ID của VD-07 và HD-01. Không thêm liên kết HD-02 vào lời giải thích cặp đã chọn.
8. Thêm chế độ hướng dẫn tại máy `B7_DEMO=1` chỉ cho ca live desktop chạy Chromium có cửa sổ. Trong chế độ này gọi `test.setTimeout(0)` rồi `await page.pause()` hai lần, lần đầu khi đã xác nhận cảnh báo và lần sau khi đã xác nhận ghép đúng. Mỗi lần đảm bảo đang ở dashboard với dòng B5 mở. Khi bấm Resume lần đầu, điều hướng lại dashboard nếu người thử vừa mở file, chờ GET hoàn tất rồi làm bước 7. Mặc định tắt và luôn bỏ qua chế độ dừng khi có biến CI. Không ghi mật khẩu, token hay hồ sơ trình duyệt ra đĩa.

### 11.2. Đáp án kiểm thử

| Thời điểm | Phải thấy |
|---|---|
| Kỳ trống | B3, B4, B5, B6 đều SKIPPED. Có hướng dẫn bổ sung dữ liệu, không tạo link giả hay phán hồ sơ đạt. |
| Đã nhập đủ bốn tệp, bên gửi trống | B3 và B4 SKIPPED do chưa nhập sản lượng. B5 WARNING với `AMBIGUOUS`, hai hóa đơn đồng hạng. B6 FAILED với một nhóm trùng vì hai hoạt động nguyên liệu có cùng category, subCategory, ngày và lượng. B6 hiện không dùng tên bên bán làm tiêu chí. |
| Đã thêm bên gửi An Phú | B5 PASSED, `CONTEXT_MATCH`, ghép VD-07 với HD-01, độ lệch 0%, cách 1 ngày. B6 vẫn FAILED. Trạng thái chung vẫn FAILED do B6. Không thay đổi B6 để làm xanh demo. |
| Bấm link VD-07, HD-01, HD-02 trong ca mơ hồ | URL có đúng `documentId`. `DocumentInspection` hiển thị ảnh của đúng file, kiểm tra `getByRole("img",{name:fileName})` và `naturalWidth > 0`. Sau mỗi lần trở lại dashboard, nếu GET đã thay báo cáo thì bấm giải thích lại. |
| Tắt riêng client B7 trong test Java hoặc giả lập HTTP lỗi | Trạng thái, số và liên kết gốc còn nguyên. Hiện nguồn BACKEND. Tắt cả FastAPI có thể ảnh hưởng B5/M2, không dùng việc đó để chứng minh B7 giữ nguyên B5. |

### 11.3. Cách Hoàng thử bằng tay

Chạy lệnh demo có cửa sổ tại mục 12. Trình duyệt thử tự đăng nhập tại `http://localhost:5173/dashboard`. Xác nhận đã chọn **Xưởng sợi B7 → B7 tháng 03/2026**. Trong **Kiểm tra hồ sơ**, bấm **Kiểm tra lại và giải thích**, mở dòng “Có 1/1 vận đơn cần kiểm tra”. Đối chiếu từng liên kết với tên tệp trên ảnh. Mở dòng thiếu sản lượng xem hướng dẫn bổ sung. Đổi EN, kiểm tra nội dung đổi theo và Network không có POST B7 mới. Bấm **Resume** trong Playwright Inspector để chương trình cập nhật bên gửi và chạy lại B7. Quan sát cặp đã chọn rồi bấm **Resume** lần nữa để kết thúc. Không dùng nút tính phát thải hoặc cấp hộ chiếu để kích hoạt B7.

## 12. Lệnh PowerShell chạy sau khi agent đã viết code

Mở PowerShell ở root dự án. Dùng Java 21, Python 3.11, Node 22 theo CI, PostgreSQL 16, Docker cho Testcontainers. Dùng `mvnw.cmd` trong Windows. Không đổi phiên bản Maven hay sửa workflow để bỏ kiểm thử. Nếu tải Maven lỗi, ghi tách lỗi tải công cụ với lỗi test.

### 12.1. Kiểm tra mã nguồn và test tự động

```powershell
Set-Location C:\AI\ecoTraceGlobal
git status --short --branch
if (Test-Path "$HOME\.jdks\jbr-21.0.11\bin\javac.exe") { $env:JAVA_HOME = "$HOME\.jdks\jbr-21.0.11" }
java -version
node --version
docker version
Push-Location ai-service
if (-not (Test-Path .\.venv\Scripts\python.exe)) { py -3.11 -m venv .venv }
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
$env:MOCK_MODE = "true"
$env:DATABASE_URL = "sqlite:///" + (Join-Path $env:TEMP ("b7-tests-" + [guid]::NewGuid().ToString("N") + ".db")).Replace("\", "/")
.\.venv\Scripts\python.exe -m pytest tests/test_reconciliation_explanation.py tests/test_reconciliation_templates.py -q
.\.venv\Scripts\python.exe -m pytest tests -q
Pop-Location

Push-Location backend
.\mvnw.cmd -v
.\mvnw.cmd -B "-Dtest=ExplanationEvidenceTest,ReconciliationExplanationClientTest,ReconciliationExplanationServiceTest,ShipmentMatchCheckTest,ReconciliationScenariosTest" test
.\mvnw.cmd -B verify
Get-ChildItem .\target\failsafe-reports -Filter "TEST-*ReconciliationExplanationIT.xml" |
  ForEach-Object { ([xml](Get-Content -LiteralPath $_.FullName -Raw -Encoding UTF8)).testsuite | Select-Object tests,failures,errors,skipped }
Pop-Location

Push-Location frontend
if (-not (Test-Path .\node_modules\.bin\vitest.cmd)) { npm.cmd ci }
npm.cmd run lint
npm.cmd test -- src/test/reconciliation
npm.cmd test
npm.cmd run build
npx.cmd playwright install chromium
npx.cmd playwright test e2e/reconciliation-explanation.spec.ts --project=chromium --workers=1 --grep "B7 mock"
Pop-Location
git diff --check
git status --short
```

Ghi mã thoát từng lệnh. Chạy tiếp các phần độc lập khi một phần lỗi. Sau khi sửa phải chạy lại phần lỗi và suite liên quan. `PostgresIntegrationTestSupport` có `disabledWithoutDocker=true`, cần kiểm tra báo cáo Failsafe thực sự có ca IT đã chạy. Không dùng riêng dòng BUILD SUCCESS để kết luận tích hợp thành công. Nếu `java -version` khác 21, trỏ `JAVA_HOME` tới JDK 21 đã cài trong phiên và kiểm tra lại bằng `.\mvnw.cmd -v`. Trên máy đã kiểm tra có thể dùng `$env:JAVA_HOME = "$HOME\.jdks\jbr-21.0.11"` nếu tệp `bin\javac.exe` còn tồn tại. Đặt trước khi chạy Maven ở từng cửa sổ.

### 12.2. Chạy toàn hệ thống trên dữ liệu thử

Trước khi chạy kiểm tra `Get-NetTCPConnection -State Listen -LocalPort 5173,8080,8001,55437 -ErrorAction SilentlyContinue`. Không dừng dịch vụ không phải của lượt thử, không đăng ký tài khoản vào DB đang dùng. Nếu cổng bận, dùng môi trường thử tách biệt cùng bộ cổng. Dùng bốn cửa sổ PowerShell mới. Lệnh này sử dụng Docker PostgreSQL mới, không đụng máy chủ trong pgAdmin của Hoàng.

**A · FastAPI và câu mẫu, không gọi Gemini**

```powershell
Set-Location C:\AI\ecoTraceGlobal\ai-service
$env:MOCK_MODE = "true"
$env:DATABASE_URL = "sqlite:///" + (Join-Path $env:TEMP ("b7-api-" + [guid]::NewGuid().ToString("N") + ".db")).Replace("\", "/")
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8001
```

**B · PostgreSQL tạm và Spring Boot**

```powershell
Set-Location C:\AI\ecoTraceGlobal\backend
if (Test-Path "$HOME\.jdks\jbr-21.0.11\bin\javac.exe") { $env:JAVA_HOME = "$HOME\.jdks\jbr-21.0.11" }
$env:SPRING_PROFILES_ACTIVE = "dev"
$env:DB_USER = "ecotrace_b7"
$env:DB_PASSWORD = [guid]::NewGuid().ToString("N")
$env:POSTGRES_PASSWORD = $env:DB_PASSWORD
$env:DB_URL = "jdbc:postgresql://127.0.0.1:55437/ecotrace_b7"
$env:AI_SERVICE_URL = "http://127.0.0.1:8001"
$env:APP_AI_SERVICE_ENABLED = "true"
$env:ACCOUNT_MAIL_ENABLED = "false"
$env:STORAGE_TYPE = "local"
$env:STORAGE_LOCAL_DIR = Join-Path $env:TEMP ("b7-files-" + [guid]::NewGuid().ToString("N"))
$env:SERVER_ADDRESS = "127.0.0.1"
$env:SERVER_PORT = "8080"
$b7Container = docker run --rm -d -p 127.0.0.1:55437:5432 -e POSTGRES_DB=ecotrace_b7 -e POSTGRES_USER=ecotrace_b7 -e POSTGRES_PASSWORD postgres:16-alpine
if ($LASTEXITCODE -ne 0 -or -not $b7Container) { throw "Không tạo được PostgreSQL thử" }
$ready = $false
foreach ($attempt in 1..60) {
    docker exec $b7Container pg_isready -h 127.0.0.1 -U ecotrace_b7 -d ecotrace_b7
    if ($LASTEXITCODE -eq 0) {
        $ready = $true
        break
    }
    Start-Sleep -Seconds 1
}
if (-not $ready) { throw "PostgreSQL thử chưa sẵn sàng" }
.\mvnw.cmd spring-boot:run
```

**C · Vite trên localhost**

```powershell
Set-Location C:\AI\ecoTraceGlobal\frontend
$env:VITE_API_BASE_URL = "/api/v1"
npm.cmd run dev -- --host localhost --strictPort
```

**D · Kiểm tra nội bộ, trình duyệt, demo**

Đặt tên test Playwright bắt đầu bằng `B7 mock desktop`, `B7 mock narrow`, `B7 live desktop` và `B7 live narrow` để bộ lọc hoạt động. Đợi Spring khởi động xong. Python có thể báo `mock_mode=true` trong lúc chạy stack thật. Điều đó chỉ xác nhận chế độ nhà cung cấp, nên dùng `source` ở từng mục để đối chiếu.

```powershell
Set-Location C:\AI\ecoTraceGlobal
Invoke-RestMethod -Uri http://127.0.0.1:8001/health
$inputJson = Get-Content .\ai-service\tests\fixtures\b7\ambiguous.request.json -Raw -Encoding UTF8
$bytes = [System.Text.Encoding]::UTF8.GetBytes($inputJson)
$result = Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8001/ai/explain-reconciliation -ContentType "application/json; charset=utf-8" -Body $bytes
$result | ConvertTo-Json -Depth 10

Set-Location frontend
$env:E2E_BASE_URL = "http://localhost:5173"
$env:B7_LIVE = "1"
npx.cmd playwright test e2e/reconciliation-explanation.spec.ts --project=chromium --workers=1 --grep "B7 live"
```

Lệnh sau chỉ chạy khi Hoàng muốn tự thao tác. Agent không bật pause trong lượt kiểm thử tự động.

```powershell
$env:B7_DEMO = "1"
npx.cmd playwright test e2e/reconciliation-explanation.spec.ts --project=chromium --workers=1 --grep "B7 live desktop" --headed
Remove-Item Env:B7_DEMO
```

### 12.3. Kiểm tra Gemini thật và dọn môi trường

Nếu đã được phép dùng khóa thử và có cấu hình hợp lệ, dừng đúng tiến trình A bằng Ctrl+C. Trong cùng cửa sổ đặt `$env:MOCK_MODE = "false"`, khởi động lại bằng lệnh uvicorn của A. Không chép key vào chat, file test hay log. Chỉ gửi fixture tổng hợp `ambiguous.request.json` ở D một lần. Kiểm tra `/health` có `mock_mode=false`, mục trả về có `source=GEMINI`, action thuộc hai lựa chọn của AMBIGUOUS, hai bản ngữ khớp action, cùng ba ID ban đầu và số đo K5 cho `B7_RECONCILIATION`. Lần thử này phải có phản hồi thật mới đánh dấu đã xác minh Gemini. Nếu thiếu key, quota, timeout hoặc BACKEND thì ghi rõ. Không cố gọi lặp. Phân biệt thử Gemini qua API nội bộ với chạy cả hệ thống dùng Gemini.

Khi thử xong dừng các tiến trình A, C, B do chính lượt thử khởi tạo bằng Ctrl+C. Trong đúng B dùng `docker stop $b7Container` để dừng container có `--rm` vừa tạo. Đóng cửa sổ để bỏ biến môi trường. Chỉ dọn file tạm do lượt này tạo sau khi xác minh đường dẫn. Không xóa dữ liệu PostgreSQL khác, file người dùng, fixture, mã test hay secret. Không dùng `git clean -fdx` hoặc reset nhánh.

## 13. Tiến độ, điều kiện nghiệm thu và báo cáo cho Hoàng

| Mốc | Kết quả cần xem được |
|---|---|
| Ngày 1 · 17/12 | GET gốc đã đối chiếu, ghi rõ nguồn fixture. Chốt hợp đồng, hoàn thành mẫu VI/EN và validators Python. Test P01–P04 trước khi gọi mô hình. |
| Ngày 2 · 18/12 | Kết nối Gemini có kiểm soát, các lỗi về BACKEND, Java lọc file và kiểm tra quyền. Có test contract hai chiều, POST B7 trả đúng report. |
| Ngày 3 · 19/12 | Thẻ B8 có nút và liên kết, kiểm tra đổi phiên, chạy đầy đủ test và demo. Lập báo cáo, bàn giao giao diện cho Vanh và hợp đồng Spring cho Thắng. |

**Điều kiện hoàn thành**

- [ ] B3–B6 đều có giải thích đúng dữ kiện, đúng trạng thái, đủ PASSED/WARNING/FAILED/SKIPPED trên toàn bộ ma trận. Tất cả tám reason B5 có test. Không sửa ngưỡng, số, quyết định hoặc liên kết hoạt động gốc.
- [ ] B5 mơ hồ và B5 đã ghép đều mở file đúng trên trình duyệt. Kiểm tra cả ca thiếu dữ liệu, file không tồn tại, xưởng/kỳ khác, dữ liệu người dùng khác, ID hoạt động được cố ý truyền làm ID file. Không để link không hợp lệ lọt vào B7.
- [ ] Không gọi B7 khi chạy GET, xét cấp hộ chiếu hoặc mở trang. Tối đa một lệnh Gemini theo một POST, không phải một lệnh mỗi check. Kết quả không phụ thuộc thứ tự trả về. Không ghi đè UI bằng phản hồi cũ.
- [ ] Mock, thiếu key, timeout và dữ liệu bịa đều có hành vi đã quy định. Không trình bày câu mẫu như kết quả Gemini thật. Có kết quả kiểm thử cụ thể từng lớp, số skip và nguyên nhân.
- [ ] Chạy thật React → Spring → PostgreSQL và Spring → FastAPI với dữ liệu thử. Kiểm tra màn hình hẹp, bàn phím, tiếng Anh và tiếng Việt. Nếu chưa chạy được, báo “chưa xác minh tích hợp” kèm lý do. Nếu chỉ thiếu lượt nhà cung cấp, báo mức xác minh riêng.
- [ ] Tạo `docs/b7-kiem-thu.md` **trong lượt triển khai**, gồm commit nền, môi trường, lệnh, bảng pass/fail/skip, fixture, expected/actual, số lần gọi, thời gian, hình minh họa không chứa thông tin nhạy cảm và phần chưa chạy. Tách bốn mức bằng chứng bên dưới. Chỉ cập nhật trạng thái B7 trong backlog nếu nhóm yêu cầu sau nghiệm thu.
- [ ] Chạy `git diff --check`, `git status --short` và kiểm tra cả file mới. Không đưa build, DB, cache, log, token, .env, ảnh hóa đơn thật hoặc báo cáo Playwright vào Git. Giữ source test và fixture giả. Không tự commit hay push.

| Loại bằng chứng | Điều được phép kết luận |
|---|---|
| Test logic, mock SDK hoặc giả HTTP | Khớp mẫu, lỗi, phân quyền hoặc hành vi UI trong phạm vi đã giả lập. |
| Java IT PostgreSQL thật, client B7 giả lập | Map dữ liệu, bảo vệ tổ chức và hợp đồng Java đã kiểm tra ở DB thử. |
| Playwright live, PostgreSQL + Spring + FastAPI, `MOCK_MODE=true` | Luồng thật qua các dịch vụ, câu TEMPLATE, chưa chứng minh Gemini. |
| FastAPI gọi Gemini thật bằng fixture | SDK và nhà cung cấp đã trả lựa chọn hợp lệ cho mẫu này. Chỉ nói xuyên suốt với Gemini khi chính ca live đã chạy ở chế độ này. |

**Trả lời cuối của agent** bằng tiếng Việt. Nêu danh sách file thực thay đổi theo Python, Java, React, test và tài liệu. Ghi kết quả từng lệnh, phần chưa xác minh, hướng dẫn mở dashboard và chạy demo hai trạng thái, một ví dụ cảnh báo có link, một ví dụ đạt, một ví dụ thiếu dữ liệu. Chỉ rõ phần AI chọn và phần do backend tính. Báo riêng nếu dữ liệu thực tế khác fixture hoặc nếu cần phối hợp với Thắng và Vanh.
