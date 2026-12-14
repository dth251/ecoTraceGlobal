# Danh sách task

> Cập nhật: 13/12/2026. Bối cảnh và lý do chọn các module: [product-ideas.md](./product-ideas.md)
> Kiến thức mỗi người cần tìm hiểu trước (03/12 – 06/12): [kien-thuc-can-tim-hieu.md](./kien-thuc-can-tim-hieu.md)
> Trạng thái: `[ ]` chưa làm · `[~]` đang làm, hoặc task chung đã xong một phần · `[x]` xong

44 task, chia thành 8 nhóm, làm trong **3 tuần (07/12 – 26/12/2026)** với 5 người. Cột Ước lượng là số ngày công nếu làm theo cách thông thường; cột Phụ thuộc ghi mã task phải xong trước. Task có hai người thì mỗi người làm phần ghi trong ngoặc.

## Tiến độ

Bàn giao phần Thắng ngày 13/12/2026. Phạm vi nghiệm thu đợt 19/12 dùng dữ liệu giả lập.

| Trạng thái | Task |
| --- | --- |
| Hoàn thành | B1–B4, B6, B9, B10, K3 |
| Hoàn thành cho đợt demo | P2, D1. V15 đã chạy trên PostgreSQL kiểm thử. Dữ liệu đầu vào và các số còn chờ xác nhận được ghi trong [bộ dữ liệu dệt may](./du-lieu-det-may.md). |
| Đã triển khai trên nhánh, chờ merge | B8 (giao diện), D2 (giao diện), K4, K6 trên `b8-d2-k4-k6-doi-chieu-rang-buoc-tai-khoan-ho-chieu`. Đã đồng bộ P3/B5 từ origin/main; backend 102 unit + 62 integration PostgreSQL, AI 216 test, frontend 136 test/lint/build và desktop/mobile đều đạt. Xem [báo cáo đồng bộ](superpowers/verification/2026-12-13-origin-main-sync.md). Chưa đánh dấu `[x]` trước merge. |
| Backend hoàn thành, task chung còn mở | B5 chờ AI ghép cặp của Hoàng. B8/D2 đã có giao diện trên nhánh Native, chờ merge như dòng trên. |

- Migration mới nhất trên nhánh Native là **V17**: V16 cho K4, V17 cho K6. Bản bàn giao backend trước đó dùng V15; V14 thuộc G2.
- Kết quả bàn giao backend ban đầu ngày 13/12 đạt 92 unit test backend và 33 integration test trên PostgreSQL 18 riêng. Hai test Vault cần Docker chưa chạy trong đợt này. Frontend đạt 66 test, lint và build. AI service đạt 182 test ở chế độ giả lập. Bộ Postman Scope 2 đạt 19/19 xác nhận.
- API mới cho giao diện: `GET/PUT /organizations/me/industry-profile` (B1), `GET /reconciliation?periodId=` và `GET /reconciliation/norms` (B8), `GET /optimizer/options` (D1), `GET/PUT /facilities/{id}/optimizer-constraints` (D2).
- Ký hộ chiếu qua Vault (K3): xem [passport-signing-vault.md](./passport-signing-vault.md).

**Bàn giao kỹ thuật S2-01, S2-06, S2-07 (13/12).** Trang Chứng từ nhận tệp JSON đã duyệt, cho người dùng kiểm tra rồi mới gửi yêu cầu tính. Hai ca kWh/MWh khớp phép tính tay. Ca thiếu trường, sai tổng khung giờ và thiếu hệ số đã chạy qua HTTP. Nhóm còn nghiệm thu kết quả của từng bộ đọc, bản che và quyền chia sẻ dữ liệu thật. [Hợp đồng và kết quả đối chứng](./scope2-web.md)

### Cập nhật 05/12/2026 — Việt Anh (nhánh codex/k2-k1-g1)

- **K2 hoàn thành:** kiểm tra secret sớm, Compose production riêng project/volume; không đóng gói env/DB dev vào image AI.
- **G1 hoàn thành:** builder Merkle và snapshot chứng từ ENTERED theo tenant/kỳ; chưa làm G2–G4.
- **K1 đang làm:** cấu hình bootstrap/TLS và test local đã đạt; còn chờ VPS/domain để nghiệm thu HTTPS công khai và gia hạn.
- Kiểm chứng: 81 unit + 20 integration test backend, 5 kiểm thử Compose/build context, 4 kiểm thử HTTPS local, không skip. Xem [báo cáo triển khai](superpowers/plans/2026-12-05-k1-k2-g1-verification.md) và [runbook production](production-deployment.md).

### Cập nhật 06/12/2026 — Việt Anh (nhánh codex/k2-k1-g1)

- **G2–G4 hoàn thành trên nhánh:** snapshot bất biến khi cấp, ký root vào payload v2, API bằng chứng và kiểm tra file ngay trên trang xác minh. Hộ chiếu cũ giữ nguyên; không upload nội dung file.
- Kiểm chứng: 82 unit + 33 integration backend, 23 frontend, 12 browser desktop/mobile (2 ca backend thật), 5 kiểm thử Nginx/TLS; lint/build đạt. Xem [báo cáo và giới hạn đã biết](superpowers/verification/2026-12-06-g2-g3-g4.md), [hợp đồng API](merkle-verification-api.md).
- B1 tạm gác tại thời điểm 06/12; được triển khai lại theo cập nhật 10/12 bên dưới. Các thay đổi nhánh chưa merge/push vào main.

## Cập nhật 10/12/2026 — B1 (Việt Anh, nhánh codex/k2-k1-g1)

- **B1 hoàn thành trên nhánh:** bước Ngành & định mức trong Onboarding và tab riêng trong Cài đặt dùng chung biểu mẫu; OWNER/EDITOR ghi, VIEWER/SYSTEM_ADMIN chỉ xem B1. Giữ route Onboarding OWNER như cũ.
- Theo P1 mới: ưu tiên Dệt may, hai định mức tự khai không bắt buộc. Gợi ý lấy từ backend, ghi nguồn/giả định; số đề xuất mới của Thạch chưa được nhập thành mặc định.
- Kiểm chứng: 64 test frontend, lint/build, 16 browser checks desktop/mobile; backend 87 unit + 33 integration. Có kiểm tra HTTP và DB demo thật, gồm zero/rỗng, lưu/tải lại, quyền và decimal lớn.
- [Báo cáo kiểm chứng và giới hạn](superpowers/verification/2026-12-10-b1-industry-profile.md); đã sửa lỗi review về phiên đăng nhập, phản hồi cũ và giữ draft. Chưa merge/push vào main.

## Phân vai

| Thành viên | Vai trò | Phụ trách chính | Khối lượng (ước lượng thông thường) |
| --- | --- | --- | --- |
| **Khải** | AI: độ tin cậy | Module A (bộ phân loại đúng/sai, conformal prediction, báo cáo eval), model phát hiện bất thường (M2), giám sát chi phí Gemini (K5) | ~33 ngày |
| **Hoàng** | AI: đọc chứng từ và giải thích | Sửa lỗi đọc số (P4), gắn đáp án bộ eval (P3), model gợi ý hệ số (M1), AI ghép cặp và giải thích đối chiếu (B5, B7), bộ giải MILP và giải thích kế hoạch (D3, D4, D6) | ~30 ngày |
| **Thắng** | Backend | Module đối chiếu chéo `reconciliation` (B1–B10), nhập kho hệ số và dữ liệu giải pháp (P2, D1), khóa ký KMS (K3) | ~33 ngày |
| **Vanh** | Giao diện và hạ tầng | Màn hình Onboarding, thẻ "Kiểm tra hồ sơ", màn hình xanh/vàng, trang Optimizer, cây Merkle và trang xác minh (G1–G4), HTTPS, quên mật khẩu, phiên bản hộ chiếu | ~34 ngày |
| **Thạch** | Thuyết trình và kinh doanh | Chọn ngành, phỏng vấn doanh nghiệp, xin chứng từ thật, tìm nguồn hệ số và giá giải pháp, so sánh đối thủ (T5), slide, video demo, báo cáo | ~29 ngày |

Nguyên tắc phối hợp:

- Hoàng và Khải thống nhất định dạng dữ liệu trả về từ `ai-service` với Thắng (`schemas.py` ↔ `AiDtos.java`) trước khi làm A6, B7, M2.
- Thạch là đầu mối với doanh nghiệp: chứng từ thu được chuyển cho Hoàng gắn đáp án, nguồn hệ số chuyển cho Thắng nhập vào hệ thống.
- Họp ngắn mỗi tuần, ai xong task thì đổi trạng thái trong file này.

## Kế hoạch 3 tuần

### Điều kiện để kịp

Tổng ước lượng theo cách thông thường là khoảng 157 ngày công, trong khi 5 người × 3 tuần chỉ có 75–90 ngày công. Muốn làm đủ 43 task trong 3 tuần, nhóm cần giữ cả 4 điều kiện sau:

1. **Làm 6 ngày mỗi tuần** (Thứ Hai – Thứ Bảy), tổng 18 ngày làm việc mỗi người.
2. **Dùng công cụ AI hỗ trợ viết code và test** (Claude Code hoặc tương tự) cho mọi task lập trình, mục tiêu rút thời gian còn khoảng 55% so với cột Ước lượng.
3. **Chốt hợp đồng dữ liệu ngay ngày 1**: Hoàng, Khải và Thắng thống nhất các trường mới trong `schemas.py` ↔ `AiDtos.java` (độ tin cậy, cảnh báo bất thường, kết quả đối chiếu). Nhờ vậy giao diện và backend làm song song với AI bằng dữ liệu giả, không phải chờ nhau.
4. **Không chờ dữ liệu thật để làm code**: mọi task AI chạy trước trên bộ chứng từ giả lập; chứng từ thật về đến đâu thì bổ sung và chạy lại đến đó.

### Mốc cuối mỗi tuần

| Tuần | Thời gian | Kết quả phải có vào Thứ Bảy |
| --- | --- | --- |
| Tuần 1 | 07/12 – 12/12 | Đã chốt ngành; kho hệ số mới đã nhập; Onboarding có bước khai báo ngành; kiểm tra cân bằng vật chất và thiếu/trùng kỳ chạy được; HTTPS bật; AI gợi ý được hệ số; có cây Merkle trong hộ chiếu |
| Tuần 2 | 14/12 – 19/12 | Thẻ "Kiểm tra hồ sơ" có đủ các kiểm tra và cảnh báo bất thường; AI giải thích kết quả đối chiếu; trang xác minh Merkle; quên mật khẩu; phiên bản hộ chiếu; KMS; bộ phân loại đúng/sai đã train lần đầu; bảng so sánh đối thủ |
| Tuần 3 | 21/12 – 26/12 | Ngưỡng tự duyệt ≤ 1% sai; màn hình xanh/vàng; kế hoạch giảm phát thải và đường cong MACC; slide, video demo và báo cáo hoàn chỉnh |

### Lịch từng người

Số trong ngoặc là ngày làm việc trong tuần (1–6).

| Thành viên | Tuần 1 | Tuần 2 | Tuần 3 |
| --- | --- | --- | --- |
| **Khải** | A1 (1–2), A2 (3–4), M2 bắt đầu trên dữ liệu giả lập (5–6) | M2 hoàn thành, nối vào thẻ B8 (1–2), A3 (3), A4 (4–5), K5 (6) | A5 (1–3), A7 (4), B10 phần ai-service (5), sửa lỗi tích hợp (6) |
| **Hoàng** | P4 (1–2), M1 (3–6) | P3 gắn đáp án cho chứng từ Thạch gửi (1–2), B5 phần AI ghép cặp (3), B7 (4–6) | D3 (1–3), D4 phần tính MACC (4), D6 (5), sửa lỗi tích hợp (6) |
| **Thắng** | B1 backend (1–2), P2 nhập hệ số (3), B2 (3–4), B3 (5–6), B6 (6) | B4 (1), B5 kiểm tra (2–3), B8 API (3–4), B9 (5), K3 bắt đầu (6) | K3 hoàn thành (1–2), B10 backend (3), D1 bảng dữ liệu (4), D2 backend (5), sửa lỗi tích hợp (6) |
| **Vanh** | K1, K2 (1), B1 giao diện (2–3), G1 (4–5), G2 (6) | G3 (1), G4 (2–3), B8 giao diện (3–4), K4 (5), K6 (6) | A6 trên dữ liệu giả, nối thật khi A5 xong (1–2), D2 giao diện (3), D4 biểu đồ (4), D5 (5–6) |
| **Thạch** | P1 chốt ngành (1), P2 tìm nguồn hệ số (1–3), T1 liên hệ và phỏng vấn (2–6), P3 xin chứng từ (4–6) | T1 tiếp (1–3), P3 che thông tin và giao Hoàng (1–4), D1 thu giá giải pháp (3–4), T5 so sánh đối thủ (5–6) | T2 slide (1–3), T4 báo cáo (3–4), T3 quay video demo cùng cả nhóm (5–6) |

### Thứ tự phụ thuộc cần canh

- **P1 phải xong trong ngày 1 của tuần 1**: B1, P2, P3 đều chờ nó.
- **P2 (Thạch tìm nguồn) xong ngày 3 tuần 1** để Thắng nhập liệu; M1 làm trước với kho hệ số hiện có rồi chạy lại khi kho mới về.
- **A3 → A4 → A5 → A6 là chuỗi dài nhất**: A6 dựng giao diện trước bằng dữ liệu giả, chỉ nối dữ liệu thật vào ngày 2 tuần 3.
- **D3 cần D1 và D2**: Hoàng viết bộ giải trước với dữ liệu giải pháp hiện có trong `optimizer`, Thắng thay bằng số liệu thật ở D1.
- **T3 (video demo) làm cuối cùng** vì cần B8, A6, D5 đã chạy.

### Rủi ro và phương án dự phòng

| Rủi ro | Dấu hiệu | Phương án |
| --- | --- | --- |
| Chưa xin được chứng từ thật | Hết tuần 1 chưa có nhà máy đồng ý | Train và đánh giá trên bộ giả lập, ghi rõ trong báo cáo là số liệu giả lập; Thạch tiếp tục xin sau 3 tuần |
| Một người trễ quá 2 ngày | Mốc Thứ Bảy không đạt | Họp ngay Chủ Nhật, chuyển task không phụ thuộc sang người đang nhanh hơn |
| Tích hợp giữa các phần bị lỗi | Ngày 6 tuần 3 chưa chạy đủ luồng demo | Ưu tiên sửa luồng demo; tạm ẩn tính năng chưa ổn khỏi giao diện |
| Quá tải | Làm quá 10 tiếng/ngày liên tục | Hoãn theo thứ tự: K4, K6, G4, D4, B10 (ít ảnh hưởng demo nhất) |

## Chuẩn bị chung

| Mã | Task | Người làm | Làm ở đâu | Ước lượng | Phụ thuộc | Trạng thái |
| --- | --- | --- | --- | --- | --- | --- |
| P1 | Chọn ngành thí điểm (dệt may, đồ gỗ hoặc thép/nhôm) và khu vực | Thạch | Kinh doanh | 1 ngày | – | [ ] |
| P2 | Mở rộng kho hệ số cho ngành đã chọn (nguyên liệu chính, hơi nước, các loại vận chuyển). Dùng hệ số mẫu để phát triển và kiểm thử. Cập nhật nguồn và phiên bản khi đã đối chiếu hệ số áp dụng. | Thạch (tìm nguồn), Thắng (nhập dữ liệu, migration) | `data/emission_factors_sample.csv`, migration `V8` | 5 ngày | P1 | [x] |
| P3 | Thu 30–50 chứng từ thật, che thông tin, gắn đáp án vào bộ eval | Thạch (xin và che thông tin), Hoàng (gắn đáp án) | `ai-service/eval/` | 10 ngày | P1 | [ ] |
| P4 | Sửa lỗi đọc dấu phân cách hàng nghìn kiểu Việt Nam, đối chiếu với tổng tiền chia đơn giá | Hoàng | `ai-service/app/normalize.py`, `extraction.py` | 2–3 ngày | – | [ ] |

## Module B: đối chiếu chéo và cân bằng vật chất

Phần kiểm tra viết bằng code xác định trong backend (module mới `reconciliation`); AI chỉ ghép chứng từ liên quan và giải thích bằng lời.

| Mã | Task | Người làm | Làm ở đâu | Ước lượng | Phụ thuộc | Trạng thái |
| --- | --- | --- | --- | --- | --- | --- |
| B1 | Khai báo ngành và định mức trong Onboarding + Cài đặt | Thắng (backend), Vanh (giao diện) | Backend `organization`, migration `V9` hiện có; frontend biểu mẫu dùng chung | 4–5 ngày | P1 | [x] |
| B2 | Bảng quy tắc đối chiếu theo ngành (ngưỡng, định mức mặc định) | Thắng | Backend `reconciliation`, migration | 3 ngày | B1 | [x] |
| B3 | Kiểm tra cân bằng vật chất: nguyên liệu vào ≈ sản phẩm ra + hao hụt | Thắng | Backend `reconciliation` | 4 ngày | B2 | [x] |
| B4 | Kiểm tra năng lượng trên mỗi tấn sản phẩm nằm trong khoảng của ngành | Thắng | Backend `reconciliation` | 2 ngày | B2 | [x] |
| B5 | Kiểm tra vận đơn khớp hóa đơn nguyên liệu (khối lượng, thời gian, nhà cung cấp) | Thắng (kiểm tra), Hoàng (AI ghép cặp chứng từ) | Backend; `ai-service` | 5 ngày | B2 | [~] |
| B6 | Kiểm tra liên tục theo thời gian: thiếu tháng, trùng kỳ | Thắng | Backend `reconciliation` | 2 ngày | – | [x] |
| B7 | AI giải thích kết quả đối chiếu bằng lời, kèm chứng từ liên quan | Hoàng | `ai-service/app/services/` (file mới), `main.py` | 3 ngày | B3–B6 | [ ] |
| B8 | API kết quả đối chiếu và thẻ "Kiểm tra hồ sơ" trên Dashboard | Thắng (API), Vanh (giao diện) | Backend controller; `pages/dashboard/` | 4 ngày | B3–B6 | [~] |
| B9 | Thêm điều kiện "Hồ sơ qua kiểm tra chéo" khi xét cấp hộ chiếu | Thắng | `PassportReadinessService`, `ai-service/app/services/passport.py` | 2 ngày | B8 | [x] |
| B10 | Bộ dữ liệu kiểm thử có lỗi cài sẵn và test cho từng kiểm tra | Thắng (backend), Khải (ai-service) | `backend/src/test`, `ai-service/tests` | 3 ngày | B3–B6 | [x] |

## Module A: độ tin cậy có bảo đảm

Mục tiêu: trong các trường được tự duyệt, tỷ lệ sai không quá 1%. Toàn bộ nằm trong `ai-service`, trừ màn hình nhập liệu.

| Mã | Task | Người làm | Làm ở đâu | Ước lượng | Phụ thuộc | Trạng thái |
| --- | --- | --- | --- | --- | --- | --- |
| A1 | Ghi lại đặc trưng của từng trường khi đọc: độ tin cậy LLM báo, kết quả các kiểm tra xác định, chất lượng ảnh | Khải | `app/services/extraction.py`, `app/models.py` | 3 ngày | – | [~] |
| A2 | Đọc 2–3 lần và đo độ nhất quán giữa các lần (chỉ với chứng từ bị gắn cờ để tiết kiệm chi phí) | Khải | `extraction.py`, `gemini_client.py` | 3 ngày | A1 | [~] |
| A3 | Tạo tập huấn luyện từ bộ eval và phản hồi của kiểm toán viên | Khải | `eval/`, bảng `ai_audit_feedbacks` | 3 ngày | P3, A1 | [~] |
| A4 | Huấn luyện bộ phân loại "trường đúng hay sai" và hiệu chỉnh xác suất | Khải | File mới `app/services/confidence.py` | 5 ngày | A3 | [~] |
| A5 | Conformal prediction: chọn ngưỡng tự duyệt sao cho tỷ lệ sai ≤ 1% | Khải | `confidence.py`, `eval/` | 5 ngày | A4 | [~] |
| A6 | Màn hình nhập liệu: trường xanh (tự duyệt) và vàng (cần xem); cập nhật hợp đồng dữ liệu | Vanh | `pages/documents/entry/EntryForm.tsx`, `schemas.py`, `AiDtos.java`, `api/ai.ts` | 3 ngày | A5 | [ ] |
| A7 | Báo cáo tỷ lệ tự duyệt và tỷ lệ sai thực tế sau mỗi lần chạy eval | Khải | `eval/reports/` | 2 ngày | A5 | [~] |

## Module M: model AI mới

Hai model không cần train nặng, làm được ngay với dữ liệu công khai và dữ liệu giả lập.

| Mã | Task | Người làm | Làm ở đâu | Ước lượng | Phụ thuộc | Trạng thái |
| --- | --- | --- | --- | --- | --- | --- |
| M1 | Gợi ý hệ số phát thải: embedding tên hàng và mô tả hệ số, tìm 5 hệ số gần nhất rồi xếp hạng lại; bộ đánh giá 100–200 cặp "tên hàng → hệ số", đo top-1 và top-3 | Hoàng | `app/services/classification.py`, `app/factors.py`, `eval/` | 8 ngày | P2 | [ ] |
| M2 | Phát hiện bất thường theo tháng: kWh trên mỗi tấn, nhảy đột biến, nhập trùng (Isolation Forest + ngưỡng thống kê); dữ liệu giả lập có lỗi cài sẵn; hiển thị trên thẻ "Kiểm tra hồ sơ" (B8) | Khải | File mới `app/services/anomaly.py`, `main.py` | 8 ngày | B6 | [~] |

## Module D: lập kế hoạch giảm phát thải tối ưu

Bài toán: giảm nhiều CO2 nhất trong ngân sách cho trước, hoặc đạt mục tiêu với chi phí thấp nhất. Bộ giải đặt ở `ai-service` vì OR-Tools dùng tốt nhất với Python.

| Mã | Task | Người làm | Làm ở đâu | Ước lượng | Phụ thuộc | Trạng thái |
| --- | --- | --- | --- | --- | --- | --- |
| D1 | Chuẩn bị chi phí đầu tư, tiền tiết kiệm mỗi năm, mức giảm CO₂ và ràng buộc của từng giải pháp. Dùng giá giả lập cho đợt 19/12 và cập nhật khi có báo giá đã xác nhận. | Thạch (thu thập giá), Thắng (bảng dữ liệu, migration) | Backend `optimizer`, migration | 5 ngày | P2 | [x] |
| D2 | Khai báo ràng buộc của nhà máy: diện tích mái, ngân sách, mục tiêu giảm | Thắng (backend), Vanh (giao diện) | Backend `organization`; `pages/optimizer/` | 3 ngày | B1 | [~] |
| D3 | Bộ giải MILP chọn tổ hợp giải pháp, endpoint mới | Hoàng | File mới `app/services/planner.py`, `main.py` | 5 ngày | D1, D2 | [ ] |
| D4 | Tính và vẽ đường cong chi phí cho mỗi tấn CO2 giảm (MACC) | Hoàng (tính), Vanh (vẽ biểu đồ) | `backend/.../optimizer/plan`; `pages/optimizer/` (Recharts) | 4 ngày | D3 | [~] Hoàng đã nghiệm thu dữ liệu, Vanh phụ trách biểu đồ. [Kết quả D4](d4-kiem-thu.md) |
| D5 | Màn hình nhập ngân sách hoặc mục tiêu, hiển thị kế hoạch và số năm hoàn vốn | Vanh | `pages/optimizer/OptimizerPage.tsx` | 4 ngày | D3 | [ ] |
| D6 | AI giải thích kế hoạch bằng lời, chỉ dùng số do bộ giải trả về | Hoàng | `app/services/optimization.py`, `prompts.py` | 2 ngày | D3 | [~] Đã triển khai và kiểm thử với mẫu, còn xác minh Gemini thật. [Kết quả D6](d6-kiem-thu.md) |

## Module G: cây Merkle cho hộ chiếu

Người mua kiểm tra được một hóa đơn có nằm trong hộ chiếu hay không mà không thấy các hóa đơn khác.

| Mã | Task | Người làm | Làm ở đâu | Ước lượng | Phụ thuộc | Trạng thái |
| --- | --- | --- | --- | --- | --- | --- |
| G1 | Băm từng chứng từ đã xác nhận trong kỳ và dựng cây Merkle | Vanh | Backend `passport` | 3 ngày | – | [x] |
| G2 | Ký gốc Merkle vào nội dung hộ chiếu, lưu cây | Vanh | `SigningService`, `PassportService`, migration | 2 ngày | G1 | [x] |
| G3 | API trả bằng chứng cho một chứng từ (đường đi trong cây) | Vanh | `PublicVerifyController` | 2 ngày | G2 | [x] |
| G4 | Trang xác minh: chọn file hóa đơn, băm ngay trên trình duyệt (không upload nội dung) và báo có nằm trong hộ chiếu không | Vanh | `pages/verify/PublicVerifyPage.tsx` | 3 ngày | G3 | [x] |

## Kỹ thuật để chạy thật

| Mã | Task | Người làm | Làm ở đâu | Ước lượng | Phụ thuộc | Trạng thái |
| --- | --- | --- | --- | --- | --- | --- |
| K1 | Bật HTTPS cho Nginx production | Vanh | `infra/nginx.prod.conf` | 1 ngày | – | [~] |
| K2 | Bỏ giá trị mặc định của `JWT_SECRET`, `S3_SECRET_KEY` ở môi trường production: thiếu biến thì ứng dụng dừng | Vanh | `application-prod.yml` | 0,5 ngày | – | [x] |
| K3 | Chuyển khóa ký hộ chiếu từ file sang dịch vụ quản lý khóa (KMS), có quy trình đổi khóa | Thắng | `SigningService`, `application-prod.yml` | 5 ngày | – | [x] |
| K4 | Quên mật khẩu và xác thực email | Vanh | Backend `auth`; `pages/auth/` | 4 ngày | – | [~] |
| K5 | Sao lưu cơ sở dữ liệu, giám sát lỗi, log có cấu trúc, theo dõi chi phí gọi Gemini | Khải | `infra/`, `docker-compose.yml`, `ai-service` | 3 ngày | – | [~] |
| K6 | Phiên bản và thu hồi hộ chiếu, QR cũ báo "đã có bản mới" | Vanh | Backend `passport`; `pages/passports/`, `pages/verify/` | 4 ngày | – | [~] |

## Thuyết trình và kinh doanh

| Mã | Task | Người làm | Làm ở đâu | Ước lượng | Phụ thuộc | Trạng thái |
| --- | --- | --- | --- | --- | --- | --- |
| T1 | Phỏng vấn 20–30 doanh nghiệp: ai quyết định mua, ngân sách, mức sẵn sàng trả tiền; tìm 2–3 nhà máy đồng ý thí điểm | Thạch | `docs/` (biên bản phỏng vấn) | 5 ngày | – | [ ] |
| T2 | Slide thuyết trình: vấn đề, giải pháp, số liệu đánh giá AI trên chứng từ thật, kết quả thí điểm | Thạch | `docs/nexus-2026/` | 4 ngày | A7, M1, T5 | [ ] |
| T3 | Kịch bản và video demo 2 phút: tải hóa đơn → trường xanh/vàng → cảnh báo bất thường → kiểm tra chéo → cấp hộ chiếu → quét QR → lộ trình giảm phát thải | Thạch (cả nhóm hỗ trợ quay) | `docs/nexus-2026/` | 3 ngày | B8, A6, D5 | [ ] |
| T4 | Báo cáo dự án và cập nhật proposal với số liệu thật (số chứng từ đã thử, độ chính xác, thời gian xử lý) | Thạch | `docs/nexus-2026/` | 3 ngày | T1, A7 | [ ] |
| T5 | Dùng thử hoặc xem demo các đối thủ (trước hết VertZéro của FPT), lập bảng so sánh tính năng và giá với EcoTrace, rút ra điểm khác biệt để đưa vào slide | Thạch | `docs/competitor-comparison.md` (file mới) | 2 ngày | – | [ ] |

### Bảng so sánh đối thủ (T5)

Đối thủ cần so sánh:

| Đối thủ | Thuộc về | Ghi chú | Nguồn |
| --- | --- | --- | --- |
| **VertZéro** | FPT IS (Việt Nam) | Đối thủ mạnh nhất: AI và OCR đọc hóa đơn, theo FPT tự động hóa hơn 80% quy trình kiểm kê, có báo cáo theo Nghị định 06 và CBAM, tính cấp sản phẩm, có kho hệ số ecoinvent; tặng miễn phí có thời hạn cho khách hàng BIDV | [MAE](https://en.mae.gov.vn/vertzero-vietnams-homegrown-tech-for-automated-greenhouse-gas-inventory-8865.htm), [FPT IS](https://fpt-is.com/en/vertzero), [ecoinvent](https://fpt-is.com/en/?p=22860), [FPT – BIDV](https://nhandan.vn/kiem-ke-khi-nha-kinh-bang-giai-phap-cong-nghe-viet-post880333.html) |
| **Zeroboard** | Nhật Bản, phân phối qua EGP | Có trong chương trình đào tạo kiểm kê của Bộ cho doanh nghiệp phát thải lớn | [VnEconomy](https://vneconomy.vn/co-hoi-cho-cac-doanh-nghiep-phat-thai-lon-thuc-hanh-cac-giai-phap-giam-phat-thai-khi-nha-kinh.htm), [EGP ZeroBoard](https://tailieuhoinghi.mae.gov.vn/Data/files/2024_HNCDS/EGP_ZeroBoard_TV.pdf) |
| **GreenSwift** | TPIsoftware (Đài Loan) | Nền tảng quản lý carbon dùng AI, thí điểm tại KCN Nam Cầu Kiền | [Báo Đầu tư](https://baodautu.vn/tpisoftware-ra-mat-greenswift-tai-viet-nam-voi-du-an-thi-diem-nham-thuc-day-chuyen-doi-esg-d236098.html) |
| **Green Track Pro**, **Lead On GHG** | Việt Nam | Phần mềm kiểm kê cho doanh nghiệp trong nước | Tìm thêm trang chủ |
| IBM Envizi, BSI Connect Climate, Siemens SUSTAIRA | Quốc tế | Nhắm doanh nghiệp lớn, giá cao | [BSI](https://www.bsigroup.com/vi-VN/products-and-services/bsi-connect/connect-climate/), [Siemens](https://www.siemens.com/vi-vn/products/sustaira-carbon-accounting-solution) |
| Higg FEM, Carbonfact, Sustainabill | Quốc tế | Đối thủ trong ngành dệt may (xem [product-ideas.md](./product-ideas.md)) | – |
| Vincef, PwC và công ty tư vấn | Tư vấn | Làm bằng chuyên gia, đắt và chậm | – |

Tiêu chí so sánh (mỗi đối thủ một cột, ghi "Có / Không / Chưa rõ" kèm nguồn):

1. AI đọc hóa đơn tiếng Việt (ảnh, PDF, hóa đơn điện tử XML)
2. Báo độ tin cậy từng trường, tách số tự duyệt và số cần người xem
3. Kiểm tra chéo giữa các chứng từ, cân bằng vật chất, phát hiện bất thường
4. Gợi ý hệ số phát thải có nguồn và phiên bản
5. Tính khí thải cho từng sản phẩm (kg CO2 trên mỗi sản phẩm)
6. Hồ sơ ký số, mã QR, người mua tự kiểm tra từng hóa đơn
7. Báo cáo theo Nghị định 06/2022 và theo CBAM
8. Lập kế hoạch giảm phát thải theo ngân sách
9. Giá và cách bán (thuê bao, miễn phí qua ngân hàng, theo dự án)
10. Khách hàng chính (doanh nghiệp lớn bắt buộc kiểm kê hay doanh nghiệp nhỏ xuất khẩu)

Lưu ý: tính năng của đối thủ phần lớn do họ tự công bố; ghi rõ điều gì đã tự thử, điều gì chỉ đọc từ trang giới thiệu.
