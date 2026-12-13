# Kế hoạch thực hiện phần việc của Hoàng · EcoTrace Global

**Thời gian 07–26/12/2026 · 8 đầu việc · vị trí chính trong kho mã: `ai-service/`.** Bản hướng dẫn ngày 05/12/2026, viết theo [lịch của nhóm](task-backlog.md) và [tài liệu chuẩn bị cho Hoàng](kien-thuc-can-tim-hieu.md). Các ví dụ số liệu bên dưới dùng để thử và tính tay. Các tên file, trường dữ liệu và cách kiểm thử ghi là *đề xuất* là thiết kế để triển khai.

## 1. Khi hoàn thành, người dùng làm được gì?

Hình dung nhân viên nhà máy làm báo cáo tháng. Họ tải hóa đơn dầu cho máy phát lên. **P4** giúp đọc đúng số lít. **M1** gợi ý dòng hệ số cho đúng loại nhiên liệu và mục đích sử dụng. Backend lấy giá trị của hệ số để tính phát thải. **P3** giúp nhóm kiểm tra độc lập máy đọc đúng đến đâu trên chứng từ thật.

Trong cùng kỳ có hóa đơn mua nguyên liệu và vận đơn. **B5** giúp nhận diện hai giấy tờ có thể thuộc cùng một lô. Backend kiểm tra số liệu, rồi **B7** giải thích cho nhân viên biết cần mở giấy tờ nào và kiểm tra điều gì. Khi nhà máy muốn giảm phát thải, **D3** chọn tổ hợp giải pháp theo ngân sách hoặc mục tiêu, **D4** tính chi phí trên mỗi tấn giảm được, **D6** diễn giải kế hoạch bằng tiếng người dùng.

| Ai làm việc gì? | Điểm bàn giao cho Hoàng |
|---|---|
| Thạch thu chứng từ và nguồn số liệu | Nhận bản đã che thông tin cho P3, danh mục có nguồn cho M1 và giá giải pháp cho D3. Ghi rõ khi thử bằng số giả định. |
| Thắng phụ trách backend | Thống nhất mã hệ số, dữ liệu đối chiếu, danh mục giải pháp và ràng buộc nhà máy. Backend giữ phép tính phát thải chính thức và trạng thái kiểm tra hồ sơ. |
| Khải phụ trách độ tin cậy | Phối hợp khi sửa luồng đọc hóa đơn, trao đổi định dạng nhãn P3 và các trường cần người xem lại. Khải và Hoàng review chéo phần AI. |
| Vanh phụ trách giao diện | Giao ví dụ dữ liệu cho thẻ kiểm tra hồ sơ và trang lập kế hoạch, gồm trường hợp đủ dữ liệu, thiếu dữ liệu và bài toán không có nghiệm. |

## 2. Bắt đầu trên máy Windows

**Chạy riêng AI để sửa code.** Mở PowerShell ở thư mục gốc dự án. Các lệnh sau dùng Python 3.11 như Dockerfile của AI. Dùng trực tiếp Python trong môi trường riêng để mọi lệnh cài đặt và kiểm thử chạy đúng môi trường.

```powershell
Set-Location ai-service
py -3.11 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
if (!(Test-Path .env)) { Copy-Item .env.example .env }
$env:MOCK_MODE = "true"
.\.venv\Scripts\python.exe -m pytest tests -q
.\.venv\Scripts\python.exe -m uvicorn app.main:app --port 8001
```

Mở một PowerShell khác. Gọi lệnh sau để kiểm tra máy chủ trả lời. Sau đó mở Swagger ở `http://localhost:8001/docs`, thử `POST /ai/classify-activity` với dữ liệu bên dưới. *Endpoint* là địa chỉ mà chương trình khác có thể gọi để sử dụng một chức năng.

```powershell
Invoke-RestMethod http://localhost:8001/health
```

```json
{"description":"dầu DO cho máy phát điện","unit":"L","activity_type":"FUEL"}
```

Ở bản hiện tại, dự kiến thấy `factor_code = FUEL_DIESEL` và `method = RULE`. Đây là mốc để so sánh khi làm M1. Chế độ mock cho phép thử đường đi dữ liệu bằng kết quả mẫu. Để đo chất lượng trích xuất thật, điền khóa vào `ai-service/.env`, đặt `MOCK_MODE=false` và bỏ biến môi trường đang ghi đè bằng `Remove-Item Env:MOCK_MODE -ErrorAction SilentlyContinue`. Khởi động lại tiến trình chịu ảnh hưởng. Chỉ dùng chứng từ phù hợp để gửi đến dịch vụ mô hình. [Cách chạy AI](../ai-service/README.md) · [Quy ước dữ liệu của nhóm](../README.md)

**Build và chạy cả hệ thống để nghiệm thu.** Dừng máy chủ AI local bằng Ctrl+C trước khi Compose dùng lại cổng 8001. Từ *thư mục gốc* chạy:

```powershell
docker compose up -d --build
docker compose ps
Invoke-RestMethod http://localhost:8001/health
Set-Location ai-service
.\.venv\Scripts\python.exe scripts/e2e_full_stack.py
```

Giao diện ở `http://localhost:5173`, backend tại cổng 8080. Compose nhận cấu hình AI từ môi trường của Compose hoặc file `.env` ở gốc dự án. Nếu chạy test tích hợp lần đầu, dùng dữ liệu thử. Đọc cả các mục `GAP` trong kết quả: script hiện tại kiểm tra các luồng đã biết, các tính năng Hoàng bổ sung cần ca nghiệm thu riêng ở mục 7. [Cấu hình Compose](../docker-compose.yml) · [Script kiểm tra tích hợp](../ai-service/scripts/e2e_full_stack.py)

## 3. Lịch 18 ngày làm việc

Các mã và ngày theo backlog. Cột cuối là sản phẩm cụ thể đề xuất để chốt từng ngày.

| Ngày | Việc chính | Cuối ngày có gì để kiểm tra? |
|---|---|---|
| 07/12 | Chốt hợp đồng dữ liệu cùng Khải, Thắng. Chạy bản gốc của P4. | Một ví dụ request/response và một hóa đơn giả tái hiện lỗi dấu phân cách. |
| 08/12 | Sửa P4, kiểm thử với dấu Việt, dấu Anh và chiết khấu. | Kết quả trước/sau trên cùng bộ mẫu và danh sách trường cần xem lại. |
| 09/12 | M1: chốt danh mục và mã trả về, chuẩn bị bộ đề. | Danh sách mã hợp lệ, ví dụ nhãn đúng và kết quả cách phân loại cũ. |
| 10/12 | Viết tìm kiếm theo nghĩa. | Mỗi mô tả trả tối đa 5 ứng viên phân biệt, truy được về dòng danh mục. |
| 11/12 | Nối bước xếp hạng và hoàn thiện bộ 100–200 cặp. | Một mô tả đi hết từ API đến danh sách xếp hạng, thử cả lỗi mô hình. |
| 12/12 | Chấm M1, xem lỗi và chạy lại với kho P2 hiện có. | Báo cáo top‑1, top‑3, số mẫu, phiên bản danh mục và ví dụ sai. |
| 14–15/12 | P3: nhận từng đợt chứng từ từ Thạch, gắn và rà đáp án. | Bộ dữ liệu đọc được bằng script eval, ghi nhận số thật đã nhận so với mục tiêu 30–50. |
| 16/12 | B5: nối thông tin AI với cặp vận đơn – hóa đơn. | Ví dụ ghép đúng, hai ứng viên gần nhau, không có ứng viên. |
| 17/12 | B7: lấy mẫu kết quả đối chiếu thực tế từ backend. | Thống nhất trường trạng thái, số liệu và ID chứng từ cần trả cho giao diện. |
| 18/12 | Viết diễn giải và kiểm tra các dẫn chứng. | Lời giải thích mở được đúng chứng từ, có phương án khi Gemini lỗi. |
| 19/12 | Chạy thử thẻ kiểm tra hồ sơ cùng Thắng và Vanh. | Từ cảnh báo truy được về tài liệu gốc. Bàn giao P3 cho Khải theo số liệu thực nhận. |
| 21/12 | D3: đọc dữ liệu giải pháp và giới hạn của nhà máy. | Bài toán nhỏ có nghiệm tính tay và thống nhất đơn vị. |
| 22/12 | Viết bộ giải cho hai mục tiêu. | Chọn đúng nghiệm mẫu, báo được trường hợp mục tiêu bất khả thi. |
| 23/12 | Nối bộ giải với FastAPI và thử từ backend. | Phản hồi có trạng thái, số lượng giải pháp, tổng chi phí và CO₂e giảm. |
| 24/12 | D4: tính dữ liệu đường cong chi phí, bàn giao cho Vanh. | Bảng số có đơn vị rõ, so khớp phép tính sẵn ở backend. |
| 25/12 | D6: diễn giải đúng kế hoạch đã tính. | Câu giải thích khớp kết quả bộ giải kể cả khi không chọn giải pháp nào. |
| 26/12 | Chạy xuyên suốt, sửa lỗi tích hợp, bàn giao. | Luồng demo chạy lại được, có báo cáo test và các điểm còn thiếu. |

**Cuộc trao đổi ngày 07/12.** Mở [schemas.py](../ai-service/app/schemas.py), [AiDtos.java](../backend/src/main/java/com/ecotrace/ai/dto/AiDtos.java) và [ai.ts](../frontend/src/api/ai.ts). Với mỗi trường mới, ghi tên, kiểu, đơn vị, ý nghĩa khi để trống và một ví dụ. Chốt với Thắng cách chuyển mã nhóm AI sang mã hệ số cụ thể. Gửi ví dụ cho Vanh để có thể làm giao diện ngay khi AI đang phát triển.

## 4. Tuần 1 · Đọc số và tìm hệ số

### P4 · Đọc đúng số trên chứng từ

**Tình huống kiểm thử.** Hóa đơn ghi `1.250,5 L × 20.000 VND/L = 25.010.000 VND`. Đầu ra mong muốn là số lượng `1250.5`, đơn vị `L`. Lỗi cần bắt là máy đọc `12505` hoặc `1.2505` nhưng vẫn cho hồ sơ đi tiếp như đúng.

1. **Lần theo dữ liệu trước khi sửa.** Gemini trả về [RawExtraction](../ai-service/app/schemas.py). Trong [extraction.py](../ai-service/app/services/extraction.py), `build_result` chuẩn hóa đơn vị, còn `consistency_flags` đã kiểm tra số lượng × đơn giá với thành tiền dòng hàng. `review_fields` ghi các trường cần người xem. Tạo một ca lỗi và xác định lỗi xảy ra trước hay sau khi đổi đơn vị.
2. **Giữ được bằng chứng gốc.** Các trường số trong `RawExtraction` hiện có kiểu số. Khi đã nhận `1.25`, Python không thể biết bản in ghi `1.250` hay `1,25`. Nếu cần xử lý dấu trong code, đề xuất cho bước trích xuất trả thêm chuỗi số nguyên văn tùy chọn, cập nhật [prompts.py](../ai-service/app/prompts.py) và schema nội bộ. Giữ tương thích với kết quả cũ chỉ có số.
3. **Phân tích chuỗi tại [normalize.py](../ai-service/app/normalize.py).** Dùng mẫu có cả hai dấu để xác định quy ước khi đủ căn cứ. `1.250,5` và `1,250.5` cùng cho `1250.5`. Một dấu như `1.250` có hai cách đọc. Tận dụng định dạng khác trên chứng từ và phép tính cùng dòng. Nếu bằng chứng vẫn mâu thuẫn, đánh dấu `quantity` để người nhập xem.
4. **Đối chiếu đúng cơ sở.** Dùng số lượng trước khi đổi tấn sang kg và thành tiền của chính dòng hàng. Phân biệt tiền trước/sau chiết khấu và tổng hóa đơn có VAT. Thiếu đơn giá hoặc đơn giá bằng 0 thì bỏ phép chia. Tái dùng khoảng dung sai và luồng gắn cờ đang có. Nếu sửa prompt, cập nhật phiên bản cache theo [hướng dẫn eval](../ai-service/eval/README.md).
5. **Kiểm chứng.** Viết ca kiểm thử cho hai quy ước dấu, số mơ hồ, số đã được chuẩn hóa, thiếu tiền và có chiết khấu. Chạy qua API trích xuất với ít nhất một ảnh/PDF giả có lỗi đã biết. Ghi số đọc được và `review_fields` trước/sau, rồi kiểm tra lại mẫu điện, nhiên liệu và vật liệu cũ. Bàn giao khi trường hợp chắc chắn trả đúng số và trường hợp thiếu căn cứ có dấu hiệu để người dùng kiểm tra.

### M1 · Từ tên hàng tới dòng hệ số phù hợp

**Đầu vào** là mô tả trên chứng từ, đơn vị và loại hoạt động nếu biết. **Đầu ra cần xây** là danh sách mã ứng viên theo thứ tự phù hợp. Người lập báo cáo cần dòng hệ số để backend tính phát thải. Việc hiển thị bao nhiêu dòng và có tự chọn hay không cần thống nhất với người làm backend và giao diện.

**Điểm xuất phát.** [factors.py](../ai-service/app/factors.py) đã coi “dầu DO” và “diesel” là từ khóa của nhóm `FUEL_DIESEL`. [classification.py](../ai-service/app/services/classification.py) trả một mã khi khớp luật và dùng Gemini nếu không khớp, có khóa và đã tắt mock. Trong [CSV mẫu](../data/emission_factors_sample.csv), hai dòng `DIESEL_STATIONARY` và `DIESEL_MOBILE` tách theo mục đích sử dụng. Cả hai đang có cùng giá trị mẫu. Vì vậy phải chấm **đúng mã dòng**, kể cả khi hai giá trị tình cờ bằng nhau.

| Bước | Hoàng thực hiện | Cách biết bước đó đúng |
|---|---|---|
| 1. Chốt kho tra cứu | Với Thắng, xác định danh mục P2 đang dùng, mã, phiên bản và cách mô tả từng dòng. Ví dụ ghép tên diesel, dùng cho máy cố định, đơn vị lít và các cách gọi phổ biến vào mô tả tìm kiếm. | Mã đúng trong bộ đề tồn tại ở phiên bản kho được chấm. Có cách phân biệt mã nhóm cũ với mã dòng mới. |
| 2. Tạo bộ đề | Lưu 100–200 cặp “mô tả chứng từ → mã dòng đúng” trong thư mục [eval](../ai-service/eval). Mỗi mẫu có mã mẫu, mô tả, đơn vị, hoạt động và đáp án đã rà. Chọn cả tên viết tắt, không dấu, tiếng Anh và cặp dễ nhầm trong ngành đã chọn. | Khi chạy thử chỉ chuyển mô tả và ngữ cảnh vào máy. Giữ đáp án ở phía chương trình chấm. |
| 3. Lấy ứng viên | Dùng mô hình embedding để biến mô tả mỗi dòng thành dãy số thể hiện nghĩa. Làm một lần cho mỗi phiên bản kho và mô hình. Khi có hóa đơn, biến mô tả của nó thành dãy số bằng cùng mô hình, so độ gần và lấy tối đa 5 mã khác nhau. | Ghi lại danh sách trước khi xếp hạng. Nếu đáp án vắng mặt ở đây, sửa mô tả, đơn vị, kho hay cách tìm kiếm. |
| 4. Xếp hạng lại | Cho LLM đọc mô tả hóa đơn cùng mã, mô tả và đơn vị của các ứng viên. Yêu cầu trả mã theo thứ tự. Kiểm tra mã lạ, trùng, thiếu hoặc phản hồi lỗi. Có thể dùng thứ tự tìm kiếm ban đầu làm phương án dự phòng và ghi rõ phương pháp đã dùng. | Với “dầu DO cho máy phát tại xưởng”, máy ưu tiên dòng đốt cố định. Với “100 lít DO” thiếu mục đích, ghi nhận thiếu căn cứ chọn giữa hai dòng. |
| 5. Nối vào ứng dụng | Đề xuất thêm danh sách ứng viên có mã dòng và thứ hạng trong phản hồi. Giữ nghĩa cũ của `factor_code` cho nơi đang đọc nó cho tới khi hoàn tất ánh xạ. Chốt cách dùng trong luồng tải hóa đơn, vì `extraction.py` cũng có hàm `_resolve_factor`. | Gọi API phân loại và thử nhập hóa đơn ở đường đi thực tế. Backend tra được mã nhận về. Dữ liệu cũ và mock vẫn đọc được. |
| 6. Chấm, phân tích, bàn giao | Viết script riêng cho M1, lưu từng dự đoán trước/sau xếp hạng, phiên bản kho, số lỗi API và kết quả. So cách cũ với bản mới ở cùng cấp mã. Nếu cách cũ chỉ đưa mã nhóm, ghi rõ giới hạn so sánh. | Người khác có thể chạy lại trên cùng bộ đề và tính ra các tỷ lệ từ danh sách kết quả. |

**Một bản ghi minh họa cho file đáp án M1** (định dạng đề xuất):

```json
{"id":"fuel-001","description":"Dầu DO cho máy phát điện tại xưởng","unit":"L","expected_code":"DIESEL_STATIONARY"}
```

**Bạn chấm cái gì?** Với mỗi mẫu có một đáp án xác định, Python so mã đáp án với thứ tự máy trả. Nếu máy xếp đúng mã ở vị trí 2 thì top‑1 trượt, top‑3 đạt. Công thức: `top‑1 = số mẫu đúng ngay vị trí 1 / tổng số mẫu có đáp án`; `top‑3 = số mẫu có đáp án ở vị trí 1–3 / cùng tổng đó`. Lần gọi lỗi hoặc trả danh sách rỗng vẫn nằm trong mẫu số. Mẫu cố ý thiếu dữ liệu như “100 lít DO” có thể đánh giá riêng xem hệ thống có yêu cầu bổ sung hay không.

Ví dụ **minh họa** trên 100 câu: 60 đúng ở vị trí đầu, 30 đúng ở vị trí 2–3 và 10 ngoài ba vị trí đầu. Top‑1 = 60%, top‑3 = 90%. Trong 10 câu cuối, xem đáp án đã lọt vào 5 ứng viên chưa. Bước này chỉ ra cần sửa *tìm kiếm* hay *xếp hạng*. Giữ một phần ví dụ riêng để báo cáo cuối, tránh để các bản viết lại của cùng một câu nằm cả ở tập chỉnh lẫn tập kiểm tra. Nhóm chưa đặt mức phần trăm nghiệm thu M1 trong backlog. Ghi kết quả đo được cùng các lỗi còn lại.

## 5. Tuần 2 · Chứng từ thật và đối chiếu hồ sơ

### P3 · Gắn đáp án cho 30–50 chứng từ thật

**Khác với bộ đề M1:** một mẫu P3 là *một file chứng từ + đáp án cho các trường cần đọc*. Mục tiêu là biết máy đọc đúng số lượng, đơn vị, ngày, loại hoạt động… trên ảnh/PDF thật như thế nào.

1. Nhận các bản đã che thông tin từ Thạch theo ngành P1. Đặt bản làm việc trong thư mục dữ liệu nội bộ, dùng tên file trung tính. Theo quy ước repo, không commit chứng từ thật, dữ liệu cá nhân hay báo cáo còn chứa các giá trị nhạy cảm. Trường đã che đánh dấu theo nội dung thực sự nhìn được.
2. Mở [generate_dataset.py](../ai-service/eval/generate_dataset.py) và [scoring.py](../ai-service/eval/scoring.py). Lấy một nhãn mẫu do script sinh làm khuôn. Trong thư mục bộ mới, `labels.json` là danh sách bản ghi có `file`, `doc_type`, `expected`, thông tin bố cục/chất lượng và trường cần xem lại. `file` phải khớp đúng tên ảnh/PDF bên cạnh.
3. Đọc file bằng mắt rồi ghi giá trị đúng vào `expected` theo đơn vị đầu ra. Ví dụ hóa đơn dầu của P3 dùng mã nhóm `FUEL_DIESEL` theo hợp đồng trích xuất hiện tại. Đối với vận đơn, xem khối lượng, điểm đi/đến, quãng đường nếu có. Phân biệt trường thực sự vắng mặt với trường bị che hoặc không thể đọc. Ghi chú các trường cần loại khỏi phép đánh giá nếu cách chấm hiện tại chưa hỗ trợ trường hợp đó.
4. Đối chiếu lại một lượt với chứng từ. Đặc biệt kiểm số thập phân, đơn vị và tổng tiền có thuế. Chạy thử trên hai mẫu, mở JSON lỗi và sửa **nhãn sai** nếu xác minh được từ chứng từ. Lỗi mô hình được giữ lại trong báo cáo.
5. Khi có khóa hợp lệ, mock đã tắt và có quyền dùng bộ dữ liệu với dịch vụ AI, chạy các lệnh sau từ `ai-service/`. Tên thư mục `dataset_real` là ví dụ. Báo cáo nằm trong `eval/reports/`. Bàn giao cho Khải số mẫu theo loại, tỷ lệ đúng, lỗi thường gặp và danh sách chứng từ cần rà qua kênh dữ liệu của nhóm.

```powershell
.\.venv\Scripts\python.exe eval/run_eval.py --dataset eval/dataset_real --limit 2 --no-cache --tag p3-pilot
.\.venv\Scripts\python.exe eval/run_eval.py --dataset eval/dataset_real --no-cache --tag p3-real
```

Nếu Thạch mới giao một phần, chạy trên số đã nhận, ghi rõ số lượng thực tế và tiếp tục khi có đợt tiếp theo. Có thể phát triển bằng dữ liệu giả qua `eval/generate_dataset.py`. Báo cáo riêng kết quả thật và giả. [Hướng dẫn bộ đánh giá](../ai-service/eval/README.md)

### B5 · Ghép một vận đơn với hóa đơn nguyên liệu liên quan

**Ví dụ.** Vận đơn ghi 1.000 kg sợi. Trong kỳ có hóa đơn A ghi 1 tấn sợi của cùng bên gửi và hóa đơn B cũng ghi 1 tấn nhưng cho lô khác. Hoàng giúp backend phân biệt ứng viên bằng thông tin chứng từ. Trường “nhà cung cấp” phải xác định đúng vai trò: tên hãng vận tải và tên bên bán nguyên liệu có thể khác nhau ngay trên một lô hợp lệ.

1. Đọc [ShipmentMatchCheck.java](../backend/src/main/java/com/ecotrace/reconciliation/check/ShipmentMatchCheck.java). Backend đã chọn ứng viên theo khối lượng và ngày, dùng ngưỡng cấu hình và tránh dùng lại hóa đơn đã ghép. Code ghi rõ vận đơn hiện thiếu trường nhà cung cấp. Thống nhất với Thắng đường lấy tên bên gửi/bên bán từ dữ liệu trích xuất, khi nào trường đó trống và lúc nào kết quả AI được đưa vào hàm ghép.
2. Đề xuất nhận danh sách ứng viên **thuộc cùng tổ chức, cơ sở và kỳ đang xét** từ backend. Mang theo ID hoạt động, ID chứng từ nguồn, ngày, khối lượng, đơn vị, tên và vai trò đối tác nếu có. Chuẩn hóa tấn/kg và tên viết tắt trước khi so. Lấy ngưỡng từ dữ liệu backend.
3. Trong [app/services](../ai-service/app/services), thêm phần đánh giá cặp ứng viên. Tận dụng luật số học để loại trường hợp lệch ngưỡng. Dùng AI so phần mô tả hoặc tên khi còn nhiều khả năng. Trả ID cặp đề xuất, lý do có thể kiểm chứng và dấu hiệu chưa đủ dữ liệu. Thắng giữ logic kết luận và xử lý xung đột khi hai vận đơn cùng trỏ về một hóa đơn.
4. Kiểm thử với một cặp rõ, hai hóa đơn gần như nhau, thiếu tên đối tác, hai vận đơn tranh một hóa đơn và trường hợp quá ngưỡng. Với ID do mô hình trả, kiểm nó có trong danh sách đầu vào. Hai bên thử trên cùng bộ dữ liệu và so với [test ghép cặp hiện có](../backend/src/test/java/com/ecotrace/reconciliation/ShipmentMatchCheckTest.java).

**Bàn giao** một ví dụ đầu vào và cặp được chọn kèm hai ID chứng từ, một ví dụ chưa đủ căn cứ và bằng chứng endpoint backend thực sự sử dụng phần AI.

### B7 · Giải thích kết quả và trỏ về đúng chứng từ

1. Lấy phản hồi thật của `GET /reconciliation?periodId=...` qua backend. Mở [CheckResult.java](../backend/src/main/java/com/ecotrace/reconciliation/CheckResult.java). Phân biệt `PASSED` (đạt), `WARNING` (cảnh báo), `FAILED` (không đạt) và `SKIPPED` (bỏ qua kiểm tra). Phân biệt ID hoạt động với ID file để liên kết mở đúng.
2. Tạo file dịch vụ mới trong [app/services](../ai-service/app/services), khai báo request/response ở [schemas.py](../ai-service/app/schemas.py) và endpoint ở [main.py](../ai-service/app/main.py). Đầu vào gồm kết quả backend, số liệu chi tiết, trạng thái và ID được phép dẫn. Đầu ra đề xuất gồm câu giải thích, việc cần kiểm tra và các ID chứng từ liên quan.
3. Viết câu mẫu trước rồi mới thêm LLM. Ví dụ với cảnh báo khớp lô: “Vận đơn VD‑02 chưa ghép được với hóa đơn nguyên liệu trong kỳ. Hãy mở VD‑02 để kiểm tra khối lượng và ngày giao.” Chỉ nêu một nguyên nhân là chắc chắn khi kết quả backend có bằng chứng cho nguyên nhân đó.
4. Kiểm tra mã chứng từ, trạng thái và số liệu sau khi sinh lời. Cách dễ kiểm soát là để mô hình chọn loại câu và các trường bằng mã, rồi dùng Python điền giá trị gốc vào câu. Nếu mô hình lỗi hoặc trả ID lạ, dùng thông điệp đã có trong kết quả backend. Thử cả `SKIPPED` để giao diện giải thích “chưa đủ dữ liệu”.

**Bàn giao** cho Vanh một cảnh báo có liên kết mở được, một kết quả đạt và một trường hợp thiếu dữ liệu. Kiểm tra văn bản diễn giải không thay đổi quyết định kiểm tra hoặc cấp hộ chiếu.

## 6. Tuần 3 · Chọn và giải thích kế hoạch giảm phát thải

### D3 · Bộ giải chọn tổ hợp giải pháp

**MILP** là cách viết bài toán có mục tiêu cần tối ưu và các giới hạn phải tuân thủ. Ví dụ, máy phải chọn giữa nâng cấp đèn và lắp điện mặt trời trong ngân sách nhà máy. Python cùng thư viện OR‑Tools tính nghiệm. Các phép cộng chi phí, giảm phát thải và kiểm tra giới hạn đều có thể đối chiếu bằng tay.

1. **Lấy đầu vào.** Backend đã có `GET /optimizer/options` và `GET /facilities/{id}/optimizer-constraints`. Đọc [AbatementOptionDto.java](../backend/src/main/java/com/ecotrace/optimizer/option/AbatementOptionDto.java) và [OptimizerConstraintDtos.java](../backend/src/main/java/com/ecotrace/optimizer/constraint/OptimizerConstraintDtos.java). Mỗi lựa chọn có giá đầu tư VND/đơn vị, tiết kiệm VND/năm/đơn vị, lượng giảm kg CO₂e/năm/đơn vị, số đơn vị tối đa và yêu cầu tài nguyên. Ràng buộc có thể để trống. Giữ lại nguồn và cờ số liệu giả định.
2. **Chuyển sang biến và ràng buộc.** Với giải pháp chỉ chọn một lần, dùng biến 0 hoặc 1. Với giải pháp có nhiều đơn vị, chốt với Thắng bước tăng và giới hạn theo đơn vị của danh mục. Nhân số lượng đã chọn với giá, mức giảm và diện tích cần dùng. Tổng chi phí ≤ ngân sách nếu đã khai báo. Tổng diện tích mái sử dụng ≤ diện tích mái nếu đã khai báo. Ngân sách bằng 0 là một giới hạn thật, khác với giá trị trống.
3. **Viết hai mục tiêu.** Chế độ ngân sách: tối đa hóa kg CO₂e giảm mỗi năm. Chế độ mục tiêu: tối thiểu hóa chi phí đầu tư trong khi đạt mức giảm yêu cầu. Nếu D2 gửi mục tiêu theo %, cần lấy phát thải cơ sở cùng phạm vi và thời gian để đổi ra kg/năm. Ví dụ cơ sở 100.000 kg/năm và mục tiêu 10% nghĩa là ít nhất 10.000 kg/năm. Thiếu cơ sở thì trả rõ đầu vào cần bổ sung.
4. **Đặt code.** Tạo `ai-service/app/services/planner.py`, khai báo OR‑Tools trong [requirements.txt](../ai-service/requirements.txt), thêm schema và endpoint mới vào [main.py](../ai-service/app/main.py). Giữ API gợi ý cũ cho caller hiện có. Phản hồi đề xuất gồm trạng thái lời giải, mã giải pháp và số lượng, tổng VND đầu tư, VND tiết kiệm/năm, kg CO₂e giảm/năm và giả định. Nếu solver mới chỉ tìm được nghiệm khả thi, trả đúng trạng thái đó.
5. **Tính tay trước khi tin bộ giải.** Dùng dữ liệu giả trong bảng sau, mỗi giải pháp chọn tối đa một lần. Thử ngân sách 100 triệu và mái 50 m². A+B là nghiệm tối ưu, giảm 11 tấn/năm. Hạ mái xuống 40 m² thì B bị loại, chỉ còn A với 4 tấn/năm. Ở chế độ chi phí thấp nhất, giữ mái 50 m² và mục tiêu 7 tấn/năm thì B đủ với 60 triệu. Đòi 12 tấn/năm thì trả “không có tổ hợp đáp ứng”.

| Giải pháp giả lập | Đầu tư | Giảm mỗi năm | Mái cần |
|---|---:|---:|---:|
| A · Thay đèn | 40 triệu VND | 4.000 kg CO₂e | 0 m² |
| B · Điện mặt trời | 60 triệu VND | 7.000 kg CO₂e | 50 m² |

**Nghiệm thu** bằng cả hai chế độ qua API, thử danh mục rỗng, chi phí vượt ngân sách và giới hạn diện tích. Đối chiếu tổng trả về với từng dòng giải pháp. Khi Thạch giao giá thật, chạy lại và ghi rõ phiên bản đầu vào.

### D4 · Tính chi phí mỗi tấn CO₂e giảm để Vanh vẽ MACC

MACC là biểu đồ giúp nhà máy thấy từng giải pháp giảm được bao nhiêu tấn mỗi năm và tốn bao nhiêu tiền cho mỗi tấn đó. [DTO của backend](../backend/src/main/java/com/ecotrace/optimizer/option/AbatementOptionDto.java) đã tính `costPerTonneCo2eVnd` và `simplePaybackYears`. Tận dụng các trường này trong `planner.py`, thống nhất cách làm tròn với Thắng.

1. Kiểm lại công thức nhóm đang dùng: `chi phí/tấn = (đầu tư / tuổi thọ năm − tiết kiệm mỗi năm) / số tấn CO₂e giảm mỗi năm`. Đổi kg sang tấn bằng cách chia 1.000. Cách tính hiện tại phân bổ đều đầu tư theo tuổi thọ.
2. Ví dụ với A ở trên, giả sử tuổi thọ 10 năm, tiết kiệm 6 triệu VND/năm. Chi phí mỗi tấn = (40 triệu / 10 − 6 triệu) / 4 = **−500.000 VND/tấn**. Dấu âm có ý nghĩa: khoản tiết kiệm hằng năm lớn hơn đầu tư phân bổ mỗi năm. Hoàn vốn đơn giản khoảng 6,67 năm.
3. Đề xuất trả dữ liệu cho Vanh theo chi phí/tấn tăng dần. Với biểu đồ cho kế hoạch đã chọn, **chiều rộng** mỗi cột là tấn giảm/năm theo số đơn vị thực sự chọn, **chiều cao** là VND/tấn. Gửi kèm mã, tên, đơn vị và mốc tấn tích lũy nếu giao diện cần. Chốt nhãn nếu giao diện muốn vẽ cả danh mục giải pháp.
4. Kiểm các trường hợp chi phí/tấn âm, hai giải pháp bằng chi phí, giảm 0 kg và tiết kiệm 0 đồng. Khi mẫu số bằng 0 thì trả giá trị trống cho chỉ số liên quan. Bàn giao bảng số cùng ca A tính tay và kiểm đơn vị trên [trang Optimizer](../frontend/src/pages/optimizer/OptimizerPage.tsx).

### D6 · Diễn giải kế hoạch bằng số đã tính

1. Đọc [optimization.py](../ai-service/app/services/optimization.py) và [prompts.py](../ai-service/app/prompts.py). Từ D3, lấy các giải pháp thực sự được chọn, chi phí, mức giảm, trạng thái và ràng buộc. Đừng nhầm danh sách gợi ý chung của API hiện tại với kết quả đã chạy bộ giải.
2. Với nghiệm A+B, dựng được câu kiểm thử: “Kế hoạch chọn thay đèn và lắp điện mặt trời. Tổng đầu tư 100 triệu đồng, dự kiến giảm 11 tấn CO₂e mỗi năm.” Chỉ nêu lý do loại một giải pháp nếu bộ giải hoặc phép kiểm tra ràng buộc cung cấp căn cứ.
3. Cho LLM chọn và diễn đạt thông tin có sẵn. Dùng trình định dạng chung để chuyển kg sang tấn và VND sang triệu đồng. Kiểm tra số, đơn vị và giải pháp theo từng trường. Khi LLM không trả lời hợp lệ, dùng câu dựng trực tiếp từ kết quả D3. Giữ nhãn giả định khi trình bày giá ước tính.
4. Kiểm thử bốn đầu ra: nghiệm tối ưu, nghiệm khả thi, không có nghiệm và thiếu dữ liệu. Người đọc cần biết họ có thể thực hiện kế hoạch nào hoặc cần bổ sung đầu vào gì. Bàn giao cho Vanh chuỗi mô tả cùng đúng đối tượng dữ liệu đã sinh ra nó.

## 7. Kiểm tra xuyên suốt và bàn giao

| Lượt thử | Thao tác theo đường người dùng đi | Bằng chứng cần giữ |
|---|---|---|
| 1 · Nhập hóa đơn | Tải hóa đơn giả có số Việt, xem số lượng đọc được, xem ứng viên hệ số, xác nhận và cho backend tính. Thử thêm một hóa đơn thiếu mục đích dùng dầu. | Số và đơn vị, trường cần rà, mã ứng viên trước/sau xếp hạng và mã hệ số cuối cùng backend sử dụng. |
| 2 · Kiểm tra hồ sơ | Tạo lô có hóa đơn nguyên liệu và vận đơn, chạy đối chiếu trong cùng kỳ. Lặp lại với vận đơn thiếu hóa đơn khớp. Mở chứng từ từ câu giải thích trên giao diện. | Cặp ID, trạng thái backend và câu B7 khớp với hồ sơ thật đang mở. |
| 3 · Lập kế hoạch | Nhập ràng buộc của bài A/B, chạy cả hai chế độ. Đổi diện tích mái và chạy lại. So lựa chọn mới với bảng MACC và lời giải thích. | Tổng đầu tư, lượng giảm, đơn vị, trạng thái solver và các số xuất hiện trên màn hình đều khớp với cùng lần chạy. |
| 4 · Mô hình gián đoạn | Mô phỏng lỗi Gemini hoặc kết quả chứa mã ngoài danh mục. Chạy lại các phần phụ thuộc mô hình. | M1/B5 thể hiện giới hạn của gợi ý. B7/D6 còn trình bày được sự kiện có sẵn. Phép tính và trạng thái backend giữ đúng. |

**Trước mỗi pull request** (đề nghị nhóm xem và gộp code), chạy từ `ai-service/`:

```powershell
.\.venv\Scripts\python.exe -m pytest tests/test_contract.py -q
.\.venv\Scripts\python.exe -m pytest tests -q
```

Khi thay đổi endpoint, thử thêm bằng Swagger và đường tích hợp thật. Với M1, đính kèm số lượng mẫu và báo cáo xếp hạng. Với P3/P4, ghi tên bộ dữ liệu, phiên bản prompt, chế độ cache và số lỗi phát hiện. Với B5/B7/D3/D4/D6, đính kèm ví dụ dữ liệu giả đủ để người review tái hiện kết quả. Ghi riêng phần đã xác minh, phần mới chạy mock và phần còn phụ thuộc dữ liệu thật.

**Quy trình nhóm:** khi bắt đầu, đánh dấu task trong backlog theo quy ước của dự án, làm trên nhánh riêng theo mã task, mở PR ghi cách kiểm thử, nhờ Khải review phần AI và nhờ người phụ trách hai phía review thay đổi hợp đồng. Khi merge, cập nhật trạng thái đúng phạm vi đã xong, nhất là B5 và D4 có nhiều người cùng làm. [Quy trình làm việc](../README.md) · [Bảng tiến độ](task-backlog.md)
