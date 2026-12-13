# Hướng dẫn agent triển khai P3 và B5 · EcoTrace Global

**Chủ việc:** Hoàng. **Kỳ kế hoạch:** 14–19/12. **Đầu ra:** một bộ chấm độ chính xác trên chứng từ thật và một chức năng ghép vận đơn với hóa đơn nguyên liệu qua API đối chiếu đang dùng. Đây là đặc tả để build. Các lệnh, trường mới và kết quả mong đợi bên dưới là yêu cầu cho lần triển khai.

| Việc | Agent xây gì | Hoàng hoặc nhóm cung cấp gì | Dấu hiệu hoàn thành |
|---|---|---|---|
| P3 | Công cụ lập bộ nhãn, kiểm tra nhãn và chấm bằng luồng trích xuất hiện có | Thạch giao bản đã che thông tin. Hoàng duyệt đáp án bằng cách nhìn file gốc đã che | Có kết quả theo trường trên số chứng từ thật đã duyệt. Mục tiêu 30–50 chứng từ phân biệt |
| B5 | Bổ sung thông tin bên gửi và loại hàng, dịch vụ so ứng viên, nối vào kiểm tra Java hiện có | Dữ liệu hoạt động của cùng xưởng và kỳ báo cáo | Gọi API đối chiếu trả đúng hai ID khi ghép được, trả lý do khi cần người xem lại |

**Phạm vi giao cho agent:** sửa Python và Java trong hai luồng này, thêm test và hướng dẫn chạy. B7, giao diện, huấn luyện mô hình, thay đổi cách tính phát thải và quy trình cấp hộ chiếu thuộc công việc khác. Dùng fixture hư cấu để phát triển cả hai phần ngay. Chỉ nghiệm thu phần dữ liệu thật của P3 theo số thực nhận. B5 chạy độc lập với việc Thạch đã giao đủ hồ sơ hay chưa.

## 1. Đọc code trước khi sửa

Các đường dẫn dưới đây tính từ thư mục gốc repo.

| Đường dẫn | Hành vi hiện có và quyết định sử dụng |
|---|---|
| [Kế hoạch Hoàng](ke-hoach-hoang.md) và [backlog](task-backlog.md) | Thạch thu và che thông tin, Hoàng lập đáp án P3. Thắng sở hữu quy tắc đối chiếu, Hoàng bổ sung phần AI cho B5. |
| [Ảnh mẫu và đáp án](../ai-service/eval/dataset_photo/labels.json) | Sáu ảnh chụp từ ba chứng từ giả lập. Dùng để hiểu định dạng, tách riêng khỏi số liệu P3 thật. |
| [run_eval.py](../ai-service/eval/run_eval.py) và [scoring.py](../ai-service/eval/scoring.py) | Runner hiện đọc danh sách trong labels.json, gọi extract_invoice rồi chấm. Scorer dùng exp.get(field), nên một trường thiếu khóa có thể bị coi như đáp án rỗng. Báo cáo hiện có footer ghi dữ liệu giả lập và xuất cả dự đoán thô. |
| [schemas.py](../ai-service/app/schemas.py), [extraction.py](../ai-service/app/services/extraction.py), [normalize.py](../ai-service/app/normalize.py) | RawExtraction → build_result → ExtractedInvoice. Số lượng đầu ra đã chuẩn hóa, ví dụ 1,25 tấn thành 1250 kg. Mã trong đáp án P3 là mã nhóm của luồng trích xuất. |
| [EntryMapper.java](../backend/src/main/java/com/ecotrace/entry/EntryMapper.java) và [DocumentEntryService.java](../backend/src/main/java/com/ecotrace/entry/DocumentEntryService.java) | Khi xác nhận chứng từ, Java lưu form vào activity_data.metadata.form, liên kết file bằng sourceDocumentId. Hóa đơn nguyên liệu dùng khóa form thực tế supplier và materialGroup. |
| [ShipmentMatchCheck.java](../backend/src/main/java/com/ecotrace/reconciliation/check/ShipmentMatchCheck.java) và [CheckSupport.java](../backend/src/main/java/com/ecotrace/reconciliation/check/CheckSupport.java) | B5 hiện lọc theo ngày, đổi đơn vị, so khối lượng và dùng mỗi hoạt động nguyên liệu một lần. Khi nhiều dòng ngang nhau kết quả có thể phụ thuộc thứ tự duyệt. |
| [ReconciliationService.java](../backend/src/main/java/com/ecotrace/reconciliation/ReconciliationService.java) và [ShipmentMatchCheckTest.java](../backend/src/test/java/com/ecotrace/reconciliation/ShipmentMatchCheckTest.java) | Backend dựng kết quả cho từng kỳ, chạy lại mỗi lần đọc. Giữ quyền truy cập, ngưỡng hiệu lực và các ca kiểm tra hiện hữu. |

**Trình tự build.** Ghi lại trạng thái Git và chạy các test nền ở mục 7. Làm P3 đến khi có thể chấm fixture. Làm B5 từ schema trích xuất tới kiểm thử API Java. Sau cùng chạy lại P3 trên phiên bản prompt cuối của B5 nếu có dữ liệu và quyền gửi. Không ghi đè thay đổi có sẵn của người dùng.

## 2. P3 · Từ chứng từ nhận được đến đáp án đã duyệt

### 2.1 Thư mục và cách nhận dữ liệu

1. Dùng thư mục riêng trên máy, mặc định `$env:LOCALAPPDATA\EcoTrace\p3`. Tạo ba thư mục con: `dataset` chứa bản đã che và `labels.json`, `drafts` chứa kết quả đọc nháp nếu có, `reports` chứa báo cáo nội bộ. Dùng UTF-8. Repo chỉ chứa công cụ, hướng dẫn và fixture hư cấu.
2. Thạch bàn giao mỗi chứng từ một file PDF/PNG/JPG/JPEG/WEBP. Đặt tên `P3-0001.pdf`, `P3-0002.jpg`… theo thứ tự nhận. Một PDF nhiều trang của cùng một chứng từ tính một mẫu. Nếu một file chứa nhiều chứng từ, yêu cầu tách tại nguồn rồi mới nhận. Hai ảnh của cùng một hóa đơn chỉ chọn bản đọc rõ nhất. Dùng SHA-256 bắt bản trùng byte và kiểm tra thủ công bản chụp khác nhau của cùng số chứng từ. Chỉ lưu mã trung tính trong báo cáo chia sẻ.
3. Mục tiêu là 30–50 chứng từ thật thuộc ngành thí điểm. Ghi số nhận theo ELECTRICITY, FUEL, MATERIAL, FREIGHT, OTHER. Nhận tất cả loại thực có, đến 50 chứng từ hợp lệ đầu tiên theo thứ tự bàn giao; ghi riêng số bản trùng và số chưa dùng. Không đặt chỉ tiêu loại bằng cách nhân bản ảnh. Sáu ảnh mẫu hiện có tính là **0 chứng từ doanh nghiệp thật**.
4. Hoàng đặt file đúng tên vào dataset, chạy lệnh init, mở ảnh gốc bên cạnh labels.json rồi điền nhãn. Khuyến nghị nhập trực tiếp cho 2 mẫu đầu để thống nhất cách đọc. OCR có thể điền nháp nếu đã có kết quả được phép sử dụng; agent không phải cài OCR mới. Mọi giá trị nháp đều cần đối chiếu. Hoàng đổi review_status sang VERIFIED sau khi rà từng trường, đánh dấu trường bị che và kiểm lại số lượng, đơn vị, ngày. Agent chỉ ghi VERIFIED nếu có xác nhận thực tế của người duyệt.

### 2.2 Hợp đồng labels.json

Giữ danh sách bản ghi cùng cấu trúc cơ bản của bộ eval cũ. P3 thêm `sha256`, `review_status` (DRAFT/VERIFIED), `reviewer` (mã nội bộ, ví dụ HOANG), `excluded_fields`. Ví dụ sau là **nhãn hư cấu** cho một ảnh hóa đơn sợi bông in “1,25 tấn”. Khi tạo file thật, init điền SHA-256 thực của file.

```json
[
  {
    "file": "P3-0001.png",
    "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
    "doc_type": "MATERIAL",
    "layout": "real_material",
    "degradation": "clean",
    "review_status": "VERIFIED",
    "reviewer": "HOANG",
    "expected": {
      "activity_type": "MATERIAL", "scope": 3, "factor_code": "MAT_COTTON",
      "supplier": null, "invoice_date": "2026-12-14", "quantity": 1250, "unit": "kg",
      "amount": 50000000, "currency": "VND", "origin": null, "destination": null,
      "transport_mode": null, "weight_kg": null, "distance_km": null
    },
    "excluded_fields": {"supplier": "REDACTED"},
    "expected_review": [], "keywords": {}
  }
]
```

| Thông tin nhìn thấy | Cách ghi đáp án |
|---|---|
| Loại chứng từ và mã nhóm | Điện → ELECTRICITY / ELEC_GRID / 2. Dầu diesel dùng làm nhiên liệu → FUEL / FUEL_DIESEL / 1. Sợi bông → MATERIAL / MAT_COTTON / 3. Vận tải đường bộ → FREIGHT / FREIGHT_ROAD / 3. Các mã còn lại tra [factors.py](../ai-service/app/factors.py). OTHER dùng scope và factor_code bằng null. Dùng loại do người duyệt đọc, không suy đáp án từ giá trị mà AI vừa trả. |
| Số, đơn vị, ngày | Ghi số JSON, dùng dấu chấm thập phân. Ghi lượng và đơn vị đầu ra theo normalize.py. Ví dụ 1.250,5 lít → 1250.5 và L; 1,25 tấn → 1250 và kg. Ngày đầy đủ ghi YYYY-MM-DD. Vận đơn ghi weight_kg; chỉ ghi distance_km khi có căn cứ trên chứng từ. |
| Tiền | amount là tổng tiền chứng từ, currency là mã tiền (đồng → VND). Phân biệt tổng thanh toán với thành tiền của một dòng. Khi có nhiều dòng và không xác định được dòng hoạt động chính, loại quantity, unit và các trường phụ thuộc chưa xác định bằng AMBIGUOUS. |
| Không in trường đó | Ghi null, không thêm vào excluded_fields. Đây là trường hợp kiểm tra xem máy có tự điền dữ liệu thiếu hay không. |
| Bị che / chữ không đọc được / có hai cách hiểu hợp lý | Ghi null trong expected, thêm trường vào excluded_fields với REDACTED / ILLEGIBLE / AMBIGUOUS. Nếu quantity bị loại và unit còn nhìn rõ, vẫn chấm unit. Mã nhóm hoặc scope không đủ căn cứ thì cũng loại riêng theo cách này. |

Các trường bắt buộc trong expected của một bản VERIFIED là toàn bộ SCORED_FIELDS trong scoring.py, kể cả các khóa có giá trị null. Với bản VERIFIED, doc_type phải xác định được và bằng expected.activity_type, layout bằng real_ + doc_type viết thường. Nếu chính loại chứng từ không thể xác định, giữ DRAFT và ghi vào số chưa duyệt. degradation nhận một giá trị theo thứ tự ưu tiên: unreadable (một phần chữ mất/hỏng), blur (mờ), glare (lóa), skew (nghiêng), clean (còn lại). expected_review và keywords dùng danh sách/map rỗng trong đợt này. Không chấm shipper_name và cargo_group mới của B5 vào điểm P3 đợt này.

### 2.3 Công cụ và quy tắc chấm

Tạo `ai-service/eval/p3.py` với ba lệnh sau. Tận dụng `extract_invoice`, bảng MIME, `SCORED_FIELDS`, `SKIP`, `CRITICAL` và `field_status` hiện có. Tách phần báo cáo P3 vì mẫu số, nhãn bị che và dữ liệu chia sẻ khác báo cáo demo. Các lệnh eval cũ và kết quả trên fixture cũ phải tiếp tục chạy.

| Lệnh dự kiến | Hành vi bắt buộc |
|---|---|
| `init --dataset DIR` | Duyệt file trực tiếp trong DIR theo tên, tính hash, thêm nhãn DRAFT có đủ khóa với null và reviewer=null. Chạy lại giữ nguyên nhãn người dùng đã sửa. Nếu file cùng tên đổi hash hoặc file khác tên trùng hash, báo cả hai tên và dừng trước khi ghi. Ghi labels.json qua file tạm rồi thay thế. |
| `validate --dataset DIR` | Offline. Kiểm tra JSON, tên file trung tính, MIME/size theo extraction, file tồn tại, hash, ID duy nhất, mỗi file có một bản ghi. Chặn tên có đường dẫn, file liên kết trỏ ra ngoài. DRAFT được đếm nhưng chưa chấm. VERIFIED bắt buộc có reviewer, đủ trường, kiểu số hữu hạn, ngày ISO hợp lệ, mã/loại/scope nhất quán khi xác định được, trường bị loại phải null, lý do thuộc ba mã trên. In số nhận/đã duyệt/chờ. |
| `score --dataset DIR --out DIR --tag TAG [--limit N]` | Validate trước. Chỉ lấy VERIFIED theo tên tăng dần, limit là số nguyên dương. Không có mẫu đã duyệt thì báo lý do, không tạo tỷ lệ. Dùng settings của dự án, buộc tắt cache cho lần chấm; chỉ chạy thật khi có khóa, MOCK_MODE=false và dữ liệu được phép gửi tới Gemini. Chỉ gửi bytes và MIME, bỏ doc_type_hint, tuyệt đối không gửi expected, tên file có ý nghĩa hay nhãn. Nếu response.mock=true thì dừng và ghi trạng thái cấu hình sai. |

**Cách đếm.** Với từng file bỏ qua SKIP[doc_type] và excluded_fields trước khi gọi field_status. Với trường có đáp án, phân loại đúng/sai/bỏ sót bằng quy tắc sẵn có (số sai khác tối đa max(0,01; 0,5% của trị tuyệt đối đáp án)). Với trường trống biết chắc, đếm riêng both_null và hallucinated. Mẫu số 0 hiển thị “không đủ dữ liệu”.

- Độ đúng theo trường = số đúng / (đúng + sai + bỏ sót). Xuất cả tử và mẫu cho từng trường. Tỷ lệ tự điền = hallucinated / (both_null + hallucinated).
- Độ đúng theo chứng từ = số chứng từ đọc đúng mọi trường quan trọng đủ căn cứ / số chứng từ có ít nhất một trường quan trọng cần chấm. Chứng từ không có trường quan trọng có thể chấm ghi riêng. Trường quan trọng lấy theo CRITICAL; both_null là đúng khi đáp án thực sự trống.
- Lỗi dịch vụ khi chấm một file: ghi CALL_ERROR, đếm vào số lần gọi và số chứng từ thất bại, các trường có đáp án tính bỏ sót, loại các trường trống của lần gọi lỗi khỏi tỷ lệ tự điền. Ghi riêng số file thực nhận, số VERIFIED, số đã thử, số phản hồi thành công, số lỗi API, số DRAFT và số trường bị loại theo lý do.
- Ghi `summary.md` và `details.json` trong thư mục con mới của out theo thời điểm UTC độ chính xác microsecond và tag (tag chỉ chữ, số, gạch ngang/gạch dưới). Summary dùng số liệu tổng hợp, phiên bản prompt/model, nguồn REAL_REDACTED, chế độ cache, phân bố theo loại. Details dùng tên file trung tính, trường, expected/predicted và loại lỗi; lưu nội bộ. Không xuất file ảnh, key hay toàn bộ exception ra log. Mã thoát 0 khi chấm hết không lỗi dịch vụ, 1 nếu có lần gọi lỗi và vẫn ghi được báo cáo, 2 cho dữ liệu/cấu hình sai. Điểm thấp vẫn là kết quả đo hợp lệ.

**Bàn giao thực tế.** Nếu có 12 bản được duyệt thì chấm 12, ghi “12/30 tối thiểu”. Nếu chưa có file thật, vẫn bàn giao công cụ và test fixture, ghi “0 chứng từ thật, chưa có điểm P3 thật”. Nếu chưa có quyền gửi tới Gemini, chỉ chạy init, validate và test cục bộ. Mốc 30–50 đo trên chứng từ phân biệt; không dùng số lượt gọi API hoặc số trang để thay thế.

## 3. B5 · Dữ liệu nào xác định hai giấy tờ cùng lô

**Quyết định kỹ thuật.** Dùng Gemini ngay ở bước đọc ảnh để lấy vai trò bên gửi và nhóm hàng. Khi đối chiếu, một dịch vụ Python so các bằng chứng đó theo quy tắc cố định. Mỗi lần mở báo cáo chỉ cần dữ liệu đã đọc. Java lọc ứng viên bằng số, nhận đề xuất, kiểm tra ID, xử lý tranh chấp và trả trạng thái. Không dùng LLM để chọn tùy ý giữa hai hóa đơn giống nhau. Thiết kế này chạy thử được cả trên máy không cấu hình Gemini bằng cách đưa dữ liệu đã xác nhận vào form qua API.

### 3.1 Đưa bằng chứng từ chứng từ tới hoạt động

1. Thêm hai trường tùy chọn, mặc định null, vào RawExtraction và ExtractedInvoice trong schemas.py: `shipper_name` (tên người gửi hàng ghi ở ô shipper/consignor/bên gửi) và `cargo_group` cho nhóm hàng thực chở trên vận đơn. cargo_group chỉ nhận COTTON, POLYESTER, STEEL, STEEL_EAF, ALUMINIUM, PLASTIC, PAPER, MDF, PLYWOOD, WOOD_SAWN. Không đủ căn cứ thì null. Phần còn lại của schema cũ vẫn hợp lệ. Với chứng từ khác FREIGHT, build_result ép cả hai trường về null.
2. Sửa `app/prompts.py`, `app/services/extraction.py` để chuyển hai trường xuyên suốt. Prompt nêu rõ shipper khác carrier/hãng tàu, consignee/bên nhận và nhà cung cấp dịch vụ. Từ “cotton yarn” hoặc “sợi bông” suy ra COTTON, “sợi” đứng riêng để null. Chỉ dùng STEEL_EAF khi mô tả nêu rõ thép lò điện/EAF. Không lấy chất liệu container làm hàng hóa. Tăng PROMPT_VERSION hiện tại trong `app/cache.py` một phiên bản để cache cũ không che thay đổi. Java ExtractionResponse.data là Map có thể mang thêm hai trường qua luồng upload → lưu bản nháp.
3. Trong DocumentEntryService.saveEntry, khi tạo activity BILL_OF_LADING, thêm `metadata.shipmentEvidence` từ `form.shipperName`, `form.cargoGroup`; nếu **không có khóa** trong form thì lấy từ `doc.aiExtraction.data.shipper_name/cargo_group`. Nếu form có khóa nhưng để trống, tôn trọng thao tác xóa. Ghi `shipperName`, `cargoGroup` và nguồn riêng `shipperSource`, `cargoSource` (FORM, AI_DRAFT hoặc MISSING). Tên trim, rỗng → null. Nhóm sai enum → null. Gọi lại saveEntry phải thay bằng dữ liệu lần lưu mới. Không thay cơ sở tính trọng lượng/ngày đã được người dùng xác nhận.
4. Hóa đơn nguyên liệu dùng `metadata.form.supplier` là bên bán, `metadata.form.materialGroup` là nhóm; thiếu nhóm thì thử `activity.subCategory`. GENERIC, ngoài danh sách, null và chuỗi rỗng đều là chưa biết. Vận đơn cũ chưa có shipmentEvidence đọc `metadata.form.shipperName/cargoGroup` nếu có, còn lại coi là thiếu. Không backfill, không suy diễn shipper từ trường supplier của vận đơn. Giữ khả năng chạy cho dòng nhập tay/import và sourceDocumentId=null. Không sinh ID file thay thế.

### 3.2 Lọc ứng viên ở Java

- Điểm nối duy nhất là check SHIPMENT_MATCH. Dùng danh sách trong ReconciliationContext đã giới hạn bởi organization và period sau khi kiểm tra quyền. Chỉ ghép hai hoạt động cùng facilityId. Chỉ xét UPSTREAM_TRANSPORT và PURCHASED_MATERIAL. Giữ cách đọc weightKg từ metadata như hiện tại; quantity của vận chuyển có thể là tkm nên không dùng thay cho kg. Bỏ vận đơn thiếu cân nặng hoặc trọng lượng ≤0 như baseline; thêm số lượng bị bỏ vào details. Nếu không còn vận đơn hợp lệ, trả SKIPPED.
- Duyệt vận đơn theo ngày tăng, rồi UUID tăng theo chuỗi chuẩn. Đổi lượng hóa đơn sang kg bằng CheckSupport.sum và UnitConverter. Khối lượng hóa đơn ≤0 hoặc đơn vị không quy ra khối lượng → bỏ. Ngày so sánh là hai activityDate đã lưu. Lấy SHIPMENT_WEIGHT_TOLERANCE_PCT và SHIPMENT_DATE_WINDOW_DAYS từ ctx.norms(), gồm cả hai biên. Dùng đúng CheckSupport.deviationPct(shippedKg, invoicedKg).abs(), mẫu số là kg trên hóa đơn, làm tròn HALF_UP 2 chữ số như backend hiện tại. Giá trị mặc định trong test là 5% và 30 ngày.
- Danh sách ứng viên hợp lệ ban đầu sắp theo (độ lệch %, số ngày, UUID) tăng. UUID chỉ dùng giữ thứ tự ổn định. Khi đầu mối chứng từ trùng: không ghép vận đơn với chính file đó, và một sourceDocumentId hóa đơn đã dùng thì các hoạt động khác cùng file cũng hết khả dụng. Khi thiếu ID file, khóa giữ chỗ là ID hoạt động. Giữ quan hệ một vận đơn ↔ một hóa đơn theo cách backend đang xử lý. Chia chuyến/gộp nhiều hóa đơn để người dùng rà.

### 3.3 API so bằng chứng và hợp đồng cố định

Tạo `ai-service/app/services/shipment_matching.py`, request/response trong schemas.py, route nội bộ `POST /ai/match-shipments` trong main.py. Thêm record Java tương ứng dưới `com/ecotrace/ai/dto/AiDtos.java` và client riêng `ShipmentMatchClient.java` dưới `com/ecotrace/reconciliation/`. Dùng URL và cờ enabled từ AiServiceProperties, RestClient có connect timeout 1 giây và read timeout 2 giây riêng cho B5. Tránh phụ thuộc AiServiceClient đang mang cả SummaryService. Thêm dependency duy nhất này vào ShipmentMatchCheck qua constructor. Unit test hiện có dùng mock client không gọi mạng.

**Request ví dụ** (ngày và kg đã kiểm tra tại Java):

```json
{"shipments":[{"shipment_id":"00000000-0000-4000-8000-000000000001","shipper_name":"Công ty TNHH An Phú","cargo_group":"COTTON","candidates":[
  {"material_id":"00000000-0000-4000-8000-000000000011","seller_name":"CTY TNHH AN PHÚ","material_group":"COTTON"},
  {"material_id":"00000000-0000-4000-8000-000000000012","seller_name":"Minh Long","material_group":"COTTON"}
]}]}
```

**Response yêu cầu:**

```json
{"shipments":[{"shipment_id":"00000000-0000-4000-8000-000000000001","comparisons":[
  {"material_id":"00000000-0000-4000-8000-000000000011","party":"MATCH","cargo":"MATCH"},
  {"material_id":"00000000-0000-4000-8000-000000000012","party":"DIFFERENT","cargo":"MATCH"}
]}]}
```

- Bốn khóa tên/nhóm nhận string hoặc null; tên tối đa 256 ký tự, nhóm thuộc enum trên hoặc null. Java chuyển tên quá dài thành null, tránh trùng giả do cắt ngắn. ID là UUID của **hoạt động**. Một request tối đa 32 vận đơn, mỗi vận đơn 1–32 ứng viên. Mỗi shipment_id duy nhất, material_id duy nhất trong một danh sách, cho phép cùng material_id xuất hiện ở hai vận đơn. Trùng ID, UUID sai, thiếu khóa bắt buộc hoặc dư khóa → HTTP 422. Response có đúng một kết quả cho từng cặp đầu vào. Endpoint chỉ so dữ liệu cấu trúc, không nhận file hay gọi Gemini.
- Chuẩn hóa tên bằng casefold, Unicode NFD, bỏ dấu tổ hợp, đổi đ thành d, thay dấu câu bằng khoảng trắng, gộp khoảng trắng. Chuẩn hóa các cụm nguyên từ: cty → cong ty; trach nhiem huu han → tnhh; co phan → cp. Giữ loại hình doanh nghiệp. Hai tên chuẩn hóa không rỗng bằng nhau → MATCH. Nếu khác, bỏ tiền tố pháp nhân dài nhất trong [cong ty tnhh, cong ty cp, cong ty, tnhh, cp] để so phần tên riêng. Phần tên riêng bằng nhau nhưng tên đầy đủ khác → UNKNOWN (có thể là tên rút gọn); nếu một tên thiếu, chỉ còn tiền tố, hoặc hai tên riêng có tập từ giao nhau → UNKNOWN. Hai tên riêng có đủ chữ và không có từ chung → DIFFERENT. Đây là mức so bằng chứng trên văn bản; DIFFERENT chặn ghép tự động chứ không kết luận hai pháp nhân khác nhau.
- Hai nhóm cụ thể bằng nhau → cargo MATCH. Hai nhóm cụ thể khác → DIFFERENT, riêng STEEL và STEEL_EAF → UNKNOWN vì một tên chỉ nhóm rộng. Thiếu một bên → UNKNOWN. Kết quả trả lại theo thứ tự request. Test chuỗi có dấu, chuỗi ngắn, tên gần giống và tên trống.
- Java gửi ứng viên trước bước giữ chỗ. Bỏ qua gọi Python khi không có **bất kỳ** cặp nào có dữ liệu hai phía để so cùng một tiêu chí; coi party/cargo là UNKNOWN. Khi >32 ứng viên cho một vận đơn, đánh dấu TOO_MANY_CANDIDATES, không cắt danh sách rồi tự chọn. Nhóm vận đơn cần so thành batch tối đa 32, duyệt theo thứ tự đã nêu. Nếu một batch lỗi HTTP/timeout, các batch còn lại trong cùng lần GET chuyển sang chế độ dự phòng để tránh chờ lặp. Không retry ngầm. Nếu response chứa ID ngoài danh sách, thiếu/thừa/trùng cặp hoặc giá trị ngoài enum, bỏ toàn bộ batch đó. Mỗi lần GET có danh sách giữ chỗ riêng, không ghi cặp vào DB.

### 3.4 Quyết định cuối cùng của Java

Áp dụng theo thứ tự trong bảng. Một cặp được chọn phải nằm trong các ứng viên còn khả dụng ở lượt của vận đơn đó.

| Điều kiện theo thứ tự | Quyết định |
|---|---|
| Không có ứng viên qua ngưỡng / tất cả đã được dùng | Không ghép. Ghi NO_ELIGIBLE_CANDIDATE / ALREADY_USED tương ứng. |
| Quá giới hạn 32 trước giữ chỗ | Không ghép. Ghi TOO_MANY_CANDIDATES. |
| Có dữ liệu hai phía cần so, nhưng service tắt, lỗi hoặc batch sai | Không ghép vận đơn cần so. Ghi EVIDENCE_UNAVAILABLE. Vận đơn chỉ có số và ngày vẫn xử lý được. |
| party hoặc cargo bằng DIFFERENT | Loại ứng viên đó. Nếu hết toàn bộ ứng viên khả dụng vì lý do này, ghi CONFLICTING_EVIDENCE. |
| Còn ít nhất một ứng viên | Sắp ưu tiên theo (số tiêu chí MATCH giảm dần, độ lệch khối lượng tăng dần, số ngày tăng dần). Nếu hạng đầu duy nhất thì chọn, giữ chỗ hóa đơn. Ghi CONTEXT_MATCH nếu có ≥1 MATCH, ngược lại ghi NUMERIC_MATCH. |
| Có ≥2 ứng viên đồng hạng đầu ở cả ba tiêu chí | Không ghép, ghi AMBIGUOUS; liệt kê các ứng viên đồng hạng cho người duyệt. Không lấy UUID làm căn cứ phân xử. |

Giữ code, status, trường số liệu và details cũ. PASSED khi mọi vận đơn đủ điều kiện đều được ghép, WARNING khi còn vận đơn chưa ghép, SKIPPED như mục 3.2. Hóa đơn dư không tự sinh cảnh báo. Bổ sung `details.skippedNoWeight` (kể cả khi SKIPPED), trong mỗi phần tử `pairs` thêm `reason, party, cargo`. Thêm `details.unmatchedDetails` gồm `shipmentActivityId, shipmentDocumentId, reason, candidateCount, candidates`. candidateCount đếm ứng viên số ban đầu, candidates chứa cặp ID hoạt động/file của các ứng viên liên quan tới lý do: đồng hạng đầu nếu AMBIGUOUS, rỗng nếu không qua ngưỡng, còn lại tối đa 32 ứng viên đầu theo thứ tự số. Các trường file dùng null khi thiếu. Đưa các ID chứng từ thực sự liên quan vào documentIds của check, loại null/trùng; giữ ý nghĩa activityIds cũ. Với trạng thái SKIPPED giữ thông điệp cũ; với WARNING dùng câu trung tính song ngữ “Có X/Y vận đơn cần kiểm tra” để không gán nhầm nguyên nhân. Phần diễn giải cho người dùng là B7.

## 4. Ca minh họa bắt buộc từ đầu đến cuối

Tạo bằng fixture hư cấu trong môi trường test. Cùng tổ chức, xưởng và kỳ: VD-07 ngày 15/12 chở 1.250 kg sợi bông, bên gửi “Công ty TNHH An Phú”. HD-01 và HD-02 cùng ngày 14/12, mỗi hóa đơn 1,25 tấn sợi bông; bên bán lần lượt là “CTY TNHH AN PHÚ” và “Minh Long”.

1. P3: dùng một ảnh có đáp án số lượng 1250, unit kg. Khi dự đoán là 1.25 kg, phải ghi sai quantity. Nếu supplier bị che thì loại riêng khỏi điểm, dù AI có đưa ra tên.
2. B5: đưa bản nháp có shipper_name và cargo_group qua đường lưu chứng từ, xác nhận form, kiểm tra activity mang đúng giá trị. Gọi GET /api/v1/reconciliation?periodId=… bằng người dùng của tổ chức. Trong checks tìm code SHIPMENT_MATCH. Kỳ chỉ có VD-07 thì mong đợi PASSED, matched=1, unmatched=0, cặp VD-07 ↔ HD-01 có cả hai ID file thật của fixture, reason=CONTEXT_MATCH, daysApart=1 và weightDeviationPct=0.
3. Chạy lại fixture với shipper trống, hai hóa đơn cùng loại hàng, cân nặng và ngày như trên. Mong đợi WARNING, matched=0, unmatched=1, AMBIGUOUS và đúng hai ID ứng viên. Gọi GET hai lần phải ra cùng cặp/trạng thái (bỏ qua checkedAt). Tên VD-07/HD-01 là nhãn minh họa trong test; API thực trả UUID.

## 5. Ma trận kiểm thử và điều kiện nghiệm thu

| Nhóm | Tình huống bắt buộc | Kết quả cần khẳng định |
|---|---|---|
| P3 lập bộ | Init hai lần, đổi byte cùng tên, trùng bản, file thất lạc, VERIFIED thiếu reviewer/khóa expected | Chạy lại không xóa nhãn. Dữ liệu lỗi bị bắt trước khi gọi model. |
| P3 chấm | Một đúng, một sai, một bỏ sót; null thật so với trường REDACTED/ILLEGIBLE/AMBIGUOUS; DRAFT | Test khẳng định tử và mẫu của từng chỉ số. DRAFT và trường bị loại không làm tăng điểm. |
| P3 chạy | Dataset trống, toàn DRAFT, hết quota giữa chừng, mock, nhãn có cụm từ đặc trưng | Có trạng thái lỗi đúng, số lần gọi đúng, prompt không chứa nhãn. Bộ cũ vẫn chạy. Test duy nhất dùng dữ liệu thật do người duyệt xác nhận mới được báo là kết quả thật. |
| B5 trích xuất | Shipper và carrier khác nhau, chỉ có carrier, chứng từ không phải FREIGHT, cache cũ, tên bị người nhập xóa | Chọn đúng vai trò hoặc để null, dữ liệu đi qua lưu entry, không làm mất các trường P4. |
| B5 số và ngày | 1 tấn ↔ 1.000 kg; shipped 1050 kg so với 1000 kg; lệch rõ 5,1%; cách 30 và 31 ngày; vật liệu tính theo cái; vận đơn chỉ có tkm | Qua ngay biên 5% và 30 ngày theo ngưỡng test. Loại ngoài biên/sai đơn vị. Không dùng tkm để ghép. Thêm một ca thay ngưỡng trong ctx.norms để bắt lỗi hardcode. |
| B5 bằng chứng | Cùng tên qua viết tắt, tên thiếu tiền tố, tên khác, hai ứng viên như mục 4, mâu thuẫn nhóm hàng, thiếu cả tên và nhóm | Đúng MATCH/UNKNOWN/DIFFERENT, không ghép khi toàn bộ mâu thuẫn; mẫu không có thông tin tên vẫn dùng quy tắc số nếu hạng đầu duy nhất. |
| B5 tương thích | Hai vận đơn tranh một hóa đơn, nhập tay thiếu ID file, hai xưởng, hai kỳ, hai tenant, UUID giả/trùng, endpoint 422/timeout, >32 ứng viên, thứ tự input đảo | Mỗi hóa đơn chỉ dùng một lần, không trộn dữ liệu, không bịa ID, xử lý dự phòng theo bảng, kết quả ổn định. Giữ xanh các test cũ về ứng viên gần nhất. |
| B5 tích hợp | Test Java qua HTTP giả lập Python và một lần backend thật gọi FastAPI thật với dữ liệu hư cấu | Khẳng định request có đúng seller/shipper, response làm đổi cặp hoặc trạng thái. Chỉ gọi thẳng FastAPI chưa đủ chứng minh backend sử dụng kết quả. |

Đặt test P3 tại `ai-service/tests/test_p3.py`, B5 Python tại `ai-service/tests/test_shipment_matching.py`. Mở rộng ShipmentMatchCheckTest và ReconciliationApiIT. Nếu fixture hoạt động chưa có UUID do chưa persist, cấp ID cố định trong factory test cho các ca thử hợp đồng HTTP. Không nới điều kiện mã chạy thật để làm fixture qua test.

## 6. Lịch và điểm bàn giao

| Ngày | Công việc | Bằng chứng bàn giao |
|---|---|---|
| 14/12 | Dựng P3, nhận đợt đầu, duyệt thử hai file với Hoàng | Init chạy lại không mất nhãn, hai đáp án có căn cứ hoặc ghi rõ đang chờ dữ liệu |
| 15/12 | Rà các chứng từ còn lại, chạy thử chấm, ghi nhận trường hay sai | Số file thật nhận/duyệt/chấm và báo cáo nội bộ; fixture tách riêng |
| 16/12 | Nối dữ liệu B5 từ extraction qua lưu entry, xây API Python | Hai ví dụ bên gửi khác hãng vận tải và thiếu bên gửi |
| 17/12 | Nối client Java, lọc ứng viên, giữ chỗ, xử lý mơ hồ | Test cặp rõ và đồng hạng chạy qua ShipmentMatchCheck |
| 18/12 | Kiểm thử tích hợp, lỗi mạng, phạm vi dữ liệu và hồi quy P4/M1 | Kết quả Python, Java, HTTP cho từng môi trường |
| 19/12 | Kiểm lại mẫu thực trên prompt cuối và chạy hai kịch bản mục 4 | Giao Khải số liệu P3, giao Thắng cặp ID và kết quả SHIPMENT_MATCH |

## 7. Lệnh PowerShell cho agent

Từ thư mục gốc repo, dùng môi trường Python của ai-service, Java và Maven wrapper của backend. Test tích hợp dùng Docker/Testcontainers. Các lệnh p3.py và test mới bên dưới chạy sau khi agent build.

```powershell
git status --short
Push-Location ai-service
.\.venv\Scripts\python.exe -m pytest -q tests/test_scoring.py tests/test_invoice_numbers.py tests/test_factor_matching.py
Pop-Location
Push-Location backend
.\mvnw.cmd "-Dtest=ShipmentMatchCheckTest" test
Pop-Location
```

```powershell
Push-Location ai-service
$p3Root = Join-Path $env:LOCALAPPDATA 'EcoTrace\p3'
$p3Set = Join-Path $p3Root 'dataset'
$p3Out = Join-Path $p3Root 'reports'
New-Item -ItemType Directory -Force -Path $p3Set,$p3Out,(Join-Path $p3Root 'drafts') | Out-Null
.\.venv\Scripts\python.exe eval/p3.py init --dataset $p3Set
# Sau khi Hoàng rà ảnh và xác nhận các nhãn
.\.venv\Scripts\python.exe eval/p3.py validate --dataset $p3Set
.\.venv\Scripts\python.exe -m pytest -q
# Chỉ khi có dữ liệu được phép gửi, nhãn VERIFIED và GEMINI_API_KEY trong môi trường local
$env:MOCK_MODE = 'false'
.\.venv\Scripts\python.exe eval/p3.py score --dataset $p3Set --out $p3Out --tag p3-pilot --limit 2
.\.venv\Scripts\python.exe eval/p3.py score --dataset $p3Set --out $p3Out --tag p3-real
Pop-Location
Push-Location backend
.\mvnw.cmd test
.\mvnw.cmd "-Dit.test=ReconciliationApiIT" verify
Pop-Location
```

**Chạy thử hai tiến trình trên dữ liệu hư cấu.** Nếu app đang chạy thì dùng lại. Nếu cần khởi động ở local, mở một PowerShell trong `ai-service` và chạy `.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8001`. Ở PowerShell thứ hai trong `backend`, dùng cấu hình DB test của dự án, đặt `$env:AI_SERVICE_URL='http://127.0.0.1:8001'` rồi chạy `.\mvnw.cmd spring-boot:run`. Dùng một kỳ test riêng bao gồm 14–15/12/2026 và tài khoản OWNER/EDITOR. Bước này kiểm tra B5 giữa hai tiến trình, vẫn thực hiện được khi không có key Gemini.

| Thứ tự gọi trên backend (tiền tố /api/v1) | Dữ liệu chính xác cho kịch bản mục 4 |
|---|---|
| Ba lần POST /documents?periodId=…&docType=… | Mỗi lần gửi multipart trường file, ba PDF/ảnh hư cấu có nội dung và byte khác nhau. Dùng loại BILL_OF_LADING cho VD-07 và MATERIAL_INVOICE cho hai hóa đơn. Lưu ba id thật trong response. |
| PUT /documents/{id vận đơn}/ai-draft | Gửi `{"doc_type":"BILL_OF_LADING","data":{"shipper_name":"Công ty TNHH An Phú","cargo_group":"COTTON","weight_kg":1250,"invoice_date":"2026-12-15","transport_mode":"ROAD","distance_km":25}}`. Ghi rõ đây là bản nháp fixture. Nếu thử thêm với Gemini, thay JSON này bằng phản hồi extract-invoice thật và lưu kết quả riêng. |
| PUT /documents/{id vận đơn}/entry | Gửi `{"docType":"BILL_OF_LADING","data":{"bolNumber":"VD-07","mode":"ROAD","weightKg":1250,"distanceKm":25,"date":"2026-12-15"},"acknowledgeWarnings":true}`. Bỏ khóa shipperName và cargoGroup để kiểm đúng đường lấy bằng chứng từ bản nháp. |
| Hai lần PUT /documents/{id hóa đơn}/entry | Gửi `{"docType":"MATERIAL_INVOICE","data":{"supplier":"CTY TNHH AN PHÚ","materialGroup":"COTTON","quantityKg":1250,"date":"2026-12-14"},"acknowledgeWarnings":true}`; với HD-02 thay supplier bằng Minh Long. quantityKg của form luôn là kg. |
| GET /reconciliation?periodId=… | So với kết quả mục 4. Để tạo ca mơ hồ, PUT lại entry vận đơn bằng đúng JSON cũ nhưng thêm khóa `"shipperName":""` vào data. Chạy lại GET; việc nhập lại có thể đổi **ID hoạt động**, còn **ID chứng từ** dùng để mở VD-07 giữ nguyên. |

Đặt bearer token tài khoản test và UUID kỳ vào hai biến môi trường ECOTRACE_TEST_TOKEN và ECOTRACE_TEST_PERIOD của phiên PowerShell rồi đọc kết quả:

```powershell
$headers = @{ Authorization = "Bearer $env:ECOTRACE_TEST_TOKEN" }
$report = Invoke-RestMethod -Headers $headers -Uri "http://localhost:8080/api/v1/reconciliation?periodId=$env:ECOTRACE_TEST_PERIOD"
$report.checks | Where-Object code -eq 'SHIPMENT_MATCH' | ConvertTo-Json -Depth 10
```

**Mẫu báo cáo cuối cho Hoàng.** Liệt kê file thay đổi theo P3/B5, lệnh và kết quả test thực chạy; số chứng từ thật nhận/duyệt/đã gọi/thành công; số fixture riêng; tử/mẫu P3 và một lỗi có thể tái hiện bằng fixture; hai kết quả B5 mục 4 kèm reason và ID của dữ liệu test. Ghi tách ba mức kiểm chứng: kiểm thử tự động với mô hình mô phỏng, Java gọi FastAPI thật trên dữ liệu hư cấu, và Gemini thật trên dữ liệu được phép gửi. Thiếu một mức thì nêu nguyên nhân và kết quả còn chưa xác minh. Trước bàn giao, kiểm tra git status để bảo đảm chứng từ và đáp án thật chỉ ở kho nội bộ.
