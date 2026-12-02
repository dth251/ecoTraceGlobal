# Kiến thức cần tìm hiểu trước khi làm task

> Cập nhật: 02/12/2026. Đi kèm [task-backlog.md](./task-backlog.md).

Kế hoạch 3 tuần bắt đầu ngày 07/12/2026, nên mỗi người dùng **03/12 – 06/12** để tìm hiểu. Mục tiêu là đủ hiểu để bắt tay vào làm, không cần học sâu; phần nào chưa rõ thì vừa làm vừa tìm hiểu tiếp.

Mỗi người có 4 phần: **kiến thức chuyên môn**, **công nghệ và thư viện**, **code cần đọc trước**, **tài liệu gợi ý**.

## Cả nhóm (ngày 03/12)

| Nội dung | Cần hiểu đến đâu | Đọc ở đâu |
| --- | --- | --- |
| Scope 1, 2, 3 theo GHG Protocol | Mỗi loại hóa đơn (điện, dầu, nguyên liệu, vận chuyển) thuộc Scope nào | [emission-methodology.md](./emission-methodology.md) |
| Cách tính phát thải | Số liệu hoạt động × hệ số phát thải; vì sao hệ số phải có nguồn và phiên bản | [emission-methodology.md](./emission-methodology.md) |
| Luồng của hệ thống | Chứng từ → AI đọc → người duyệt → tính phát thải → phân bổ về sản phẩm → hộ chiếu ký số → quét QR | [EcoTrace_Global.md](../EcoTrace_Global.md), tự chạy thử app theo [README.md](../README.md) |
| CBAM và yêu cầu của khách châu Âu | Ai phải khai báo, nhà máy Việt Nam cần cung cấp gì | `EcoTrace.pdf` (gửi qua Zalo/Drive) mục 2.2, [product-ideas.md](./product-ideas.md) |
| Hợp đồng dữ liệu giữa các phần | `ai-service` trả JSON nào, backend nhận bằng DTO nào, giao diện gọi API nào | `ai-service/app/schemas.py`, `backend/.../ai/dto/`, `frontend/src/api/ai.ts` |
| Cách làm việc chung | Mỗi task một nhánh git, commit nhỏ, cập nhật trạng thái trong `task-backlog.md` | – |

## Khải: AI độ tin cậy và phát hiện bất thường

Task: A1–A5, A7, M2, K5, B10 (phần ai-service).

**Kiến thức chuyên môn**

| Chủ đề | Dùng cho task | Cần nắm |
| --- | --- | --- |
| Đặc trưng (feature) cho từng trường AI đọc | A1 | Độ tin cậy LLM tự báo, kết quả các kiểm tra xác định, chất lượng ảnh, độ dài và định dạng giá trị |
| Tự nhất quán (self-consistency) của LLM | A2 | Đọc 2–3 lần với nhiệt độ khác nhau, đo tỷ lệ các lần đọc ra cùng giá trị |
| Phân loại nhị phân: logistic regression, gradient boosting | A4 | Train, chia tập train/test, chỉ số precision, recall, AUC |
| Hiệu chỉnh xác suất (calibration) | A4 | Platt scaling, isotonic regression, biểu đồ reliability, chỉ số ECE |
| Conformal prediction và kiểm soát tỷ lệ lỗi | A5 | Split conformal, chọn ngưỡng sao cho tỷ lệ sai trong nhóm tự duyệt ≤ 1% có bảo đảm thống kê; vì sao cần tập hiệu chỉnh riêng |
| Phát hiện bất thường trên chuỗi thời gian | M2 | Isolation Forest, z-score dùng trung vị (MAD), tách mùa vụ (STL); tạo dữ liệu giả lập có cài lỗi (nhảy đột biến, nhập trùng, đọc sai số 0) để đo tỷ lệ bắt lỗi |
| Giám sát hệ thống | K5 | Log có cấu trúc (JSON), đếm token và chi phí mỗi lần gọi Gemini, sao lưu PostgreSQL bằng `pg_dump` |

**Công nghệ và thư viện**

- Đã có trong dự án: FastAPI, Pydantic, `google-genai`, pytest.
- Cần thêm vào `requirements.txt`: `scikit-learn`, `numpy`, `pandas`, `statsmodels` (STL). Có thể tham khảo thư viện `MAPIE` cho conformal prediction.

**Code cần đọc trước**

- `ai-service/app/services/extraction.py`, `app/models.py`, `app/gemini_client.py`: luồng đọc chứng từ hiện tại.
- `ai-service/eval/run_eval.py`, `scoring.py`, `reliability.py`, `eval/README.md`: bộ đánh giá đang có.
- Bảng `ai_audit_feedbacks`: nơi lưu phản hồi của người duyệt.

**Tài liệu gợi ý**

- Angelopoulos & Bates, *A Gentle Introduction to Conformal Prediction and Distribution-Free Uncertainty Quantification*.
- Tài liệu scikit-learn: mục *Probability calibration* và *IsolationForest*.

## Hoàng: AI đọc chứng từ, gợi ý hệ số và lập kế hoạch

Task: P3 (gắn đáp án), P4, M1, B5 (phần AI), B7, D3, D4 (phần tính), D6.

**Kiến thức chuyên môn**

| Chủ đề | Dùng cho task | Cần nắm |
| --- | --- | --- |
| Cách viết số kiểu Việt Nam | P4 | Dấu chấm phân cách hàng nghìn, dấu phẩy thập phân; đối chiếu số lượng × đơn giá ≈ thành tiền để phát hiện đọc sai |
| Gắn đáp án cho bộ đánh giá | P3 | Định dạng file đáp án hiện có, quy tắc che thông tin nhạy cảm |
| Embedding và tìm kiếm ngữ nghĩa | M1 | Model embedding đa ngôn ngữ có tiếng Việt (bge-m3, multilingual-e5 hoặc Gemini embedding), độ tương đồng cosine, tìm k kết quả gần nhất, xếp hạng lại bằng LLM |
| Đánh giá truy xuất | M1 | Độ chính xác top-1, top-3; tạo bộ 100–200 cặp "tên hàng → hệ số đúng" |
| Ghép cặp chứng từ | B5 | So khớp vận đơn với hóa đơn theo khối lượng, ngày, nhà cung cấp; khi nào dùng luật, khi nào cần AI |
| Dùng LLM không bịa số | B7, D6 | Chỉ đưa vào prompt các số do code tính ra, bắt AI trích dẫn chứng từ; kiểm tra đầu ra có số lạ thì loại |
| Quy hoạch tuyến tính nguyên hỗn hợp (MILP) | D3 | Biến nhị phân (chọn hay không chọn giải pháp), ràng buộc ngân sách và diện tích mái, hai bài toán: tối đa CO2 giảm hoặc tối thiểu chi phí |
| Đường cong MACC và hoàn vốn | D4 | Chi phí cho mỗi tấn CO2 giảm = (chi phí đầu tư quy ra hằng năm − tiền tiết kiệm mỗi năm) / CO2 giảm mỗi năm; số năm hoàn vốn, NPV cơ bản |

**Công nghệ và thư viện**

- Đã có: `google-genai` (đọc chứng từ, có hàm tạo embedding), FastAPI, Pydantic.
- Cần thêm: `ortools` (bộ giải MILP: `pywraplp` hoặc CP-SAT), `numpy`; nếu chạy embedding nội bộ thì `sentence-transformers`.

**Code cần đọc trước**

- `ai-service/app/normalize.py`, `app/services/extraction.py`, `app/prompts.py`.
- `ai-service/app/services/classification.py`, `app/factors.py`: cách đang gán mã hệ số.
- `ai-service/app/services/optimization.py` và `backend/.../optimizer/`: gợi ý giảm phát thải hiện có.
- `ai-service/eval/`: cách chấm điểm hiện tại.

**Tài liệu gợi ý**

- Google OR-Tools: hướng dẫn *Mixed-Integer Programming* (ví dụ bài toán cái túi – knapsack, gần giống bài toán chọn giải pháp trong ngân sách).
- Tài liệu Gemini API: mục *Embeddings* và *Structured output*.

## Thắng: Backend

Task: P2 (nhập dữ liệu), B1–B6, B8–B10 (phần backend), D1, D2 (phần backend), K3.

**Kiến thức chuyên môn**

| Chủ đề | Dùng cho task | Cần nắm |
| --- | --- | --- |
| Cân bằng vật chất | B3 | Nguyên liệu vào ≈ sản phẩm ra + hao hụt; tỷ lệ hao hụt hợp lý của ngành đã chọn; chọn ngưỡng sai lệch cho phép |
| Định mức năng lượng của ngành | B2, B4 | kWh và nhiên liệu trên mỗi tấn sản phẩm (Thạch cung cấp số liệu tham khảo) |
| Vận đơn và hóa đơn nguyên liệu | B5 | Các trường cần so khớp: khối lượng, ngày, nhà cung cấp, cảng |
| Kiểm tra liên tục theo kỳ | B6 | Phát hiện tháng thiếu, hai chứng từ trùng kỳ cho cùng một đồng hồ hoặc nhà cung cấp |
| Quản lý khóa (KMS) và ký số | K3 | Khóa ECDSA P-256 nằm trong KMS, ứng dụng chỉ gửi dữ liệu cần ký; mã phiên bản khóa ghi vào hộ chiếu; quy trình đổi khóa mà hộ chiếu cũ vẫn xác minh được |

**Công nghệ và thư viện**

- Java 21, Spring Boot 3.5 theo kiểu modular monolith: mỗi module có controller, service, repository, domain riêng.
- Spring Data JPA, Flyway (migration mới bắt đầu từ `V8`), Bean Validation.
- Đa doanh nghiệp: cách lọc dữ liệu theo doanh nghiệp trong `common/tenant`.
- Test: JUnit 5, Testcontainers (`./mvnw verify`).
- KMS: chọn một trong AWS KMS, Google Cloud KMS hoặc HashiCorp Vault (Transit), xem cách ký ECDSA P-256 bằng SDK Java của dịch vụ đó.

**Code cần đọc trước**

- `backend/.../organization/`: nơi thêm khai báo ngành và định mức (B1, D2).
- `backend/.../emissionfactor/` và `backend/src/main/resources/db/migration/` (V1–V7): cấu trúc kho hệ số.
- `backend/.../activity/`, `calculation/`: dữ liệu hoạt động mà các kiểm tra đối chiếu sẽ đọc.
- `backend/.../passport/SigningService.java`, `PassportService.java`, `PassportReadinessService`: ký hộ chiếu và điều kiện cấp.
- `backend/.../optimizer/`: dữ liệu giải pháp hiện có (D1).
- `backend/.../ai/`: cách backend gọi `ai-service`.

**Tài liệu gợi ý**

- Tài liệu Spring Boot và Flyway về migration.
- Tài liệu KMS của dịch vụ được chọn, mục *asymmetric signing* và *key rotation*.

## Vanh: Giao diện và hạ tầng

Task: A6, B1 và B8 (phần giao diện), D2, D4 (biểu đồ), D5, G1–G4, K1, K2, K4, K6.

**Kiến thức chuyên môn**

| Chủ đề | Dùng cho task | Cần nắm |
| --- | --- | --- |
| Cây Merkle | G1–G4 | Băm SHA-256 từng chứng từ, dựng cây từ dưới lên, đường đi bằng chứng (proof) cho một lá, cách kiểm tra lại gốc |
| Băm giống hệt nhau ở Java và trình duyệt | G1, G4 | Quy ước băm trên đúng chuỗi byte của file; Java `MessageDigest` và Web Crypto API `crypto.subtle.digest` phải cho cùng kết quả |
| Phiên bản và thu hồi hộ chiếu | K6 | Trạng thái còn hiệu lực, đã thay thế, đã thu hồi; trang xác minh báo "đã có bản mới" |
| Quên mật khẩu và xác thực email | K4 | Token dùng một lần, có hạn, lưu dạng băm; không tiết lộ email có tồn tại hay không; giới hạn số lần gửi |
| HTTPS cho Nginx | K1 | Chứng chỉ Let's Encrypt (certbot), chuyển hướng HTTP sang HTTPS, header HSTS |
| Biến môi trường bắt buộc | K2 | Spring profile `prod`, ứng dụng dừng khi thiếu `JWT_SECRET`, `S3_SECRET_KEY` |
| Hiển thị độ tin cậy | A6 | Trường xanh (tự duyệt) và vàng (cần xem), cách người dùng sửa và xác nhận |
| Đường cong MACC | D4 | Biểu đồ cột có chiều rộng thay đổi theo lượng CO2 giảm; Recharts không có sẵn nên cần tự vẽ hình cột |

**Công nghệ và thư viện**

- React 18, TypeScript, Vite, Tailwind CSS.
- TanStack Query (gọi API, cache), react-hook-form + zod (form và kiểm tra dữ liệu), zustand (trạng thái chung).
- i18next: mọi chuỗi mới phải có đủ tiếng Việt và tiếng Anh.
- Recharts (biểu đồ), Web Crypto API (băm trên trình duyệt).
- Phía backend cho G1–G3, K4, K6: Spring Boot, Spring Mail.

**Code cần đọc trước**

- `frontend/src/pages/onboarding/steps/`, `pages/dashboard/`, `pages/documents/entry/EntryForm.tsx`, `pages/optimizer/`, `pages/verify/PublicVerifyPage.tsx`, `pages/passports/`.
- `frontend/src/api/`, `src/queries/`, `src/i18n/`: cách gọi API và quản lý chuỗi hai ngôn ngữ.
- `backend/.../passport/`, `backend/.../auth/`, `infra/nginx.prod.conf`, `application-prod.yml`.

**Tài liệu gợi ý**

- MDN: *SubtleCrypto.digest()*.
- Tài liệu Recharts: mục *Customized shape*.
- OWASP Cheat Sheet: *Forgot Password*.

## Thạch: Thuyết trình và kinh doanh

Task: P1, P2 (tìm nguồn), P3 (xin chứng từ), D1 (thu giá), T1–T4.

**Kiến thức chuyên môn**

| Chủ đề | Dùng cho task | Cần nắm |
| --- | --- | --- |
| Chọn ngành thí điểm | P1 | So sánh dệt may, đồ gỗ, thép/nhôm theo: áp lực từ khách hàng, có thuộc CBAM không, dễ xin chứng từ không, nhóm có quen doanh nghiệp nào không |
| Bối cảnh pháp lý | P1, T2, T4 | CBAM (giai đoạn chính thức từ 01/01/2026), CSRD và gói sửa đổi Omnibus, Quyết định 42/2026/QĐ-TTg (2.441 cơ sở phải kiểm kê), Nghị định 06/2022 và các nghị định sửa đổi |
| Nguồn hệ số phát thải | P2 | Hệ số lưới điện Việt Nam do Bộ công bố, IPCC Emission Factor Database, bảng hệ số DEFRA/DESNZ (Anh), giá trị mặc định CBAM của EU cho thép/nhôm; ghi rõ nguồn, năm, đơn vị cho từng hệ số |
| Phỏng vấn khách hàng | T1 | Phương pháp *The Mom Test*: hỏi về việc họ đang làm và tiền họ đang chi, không hỏi "anh chị có thích sản phẩm không"; danh sách câu hỏi sàng lọc ở `EcoTrace.pdf` (gửi qua Zalo/Drive) mục 7.3 |
| Xin và che chứng từ | P3 | Cam kết bảo mật (NDA), che tên, mã số thuế, giá theo Nghị định 13/2023 về dữ liệu cá nhân; chỉ giữ số liệu cần tính |
| Giá giải pháp giảm phát thải | D1 | Chi phí đầu tư và tiền tiết kiệm của: điện mặt trời mái nhà (đồng/kWp), biến tần, đèn LED, lò hơi sinh khối, thu hồi nhiệt; lấy báo giá từ nhà cung cấp hoặc báo cáo công khai |
| Thuyết trình khởi nghiệp | T2, T3 | Cấu trúc pitch: vấn đề → giải pháp → demo → thị trường → mô hình kinh doanh → đội ngũ → số liệu đã kiểm chứng; kịch bản demo 2 phút |

**Công cụ**

- Tự chạy app và thử đủ luồng demo để hiểu sản phẩm trước khi thuyết trình.
- Công cụ làm slide và quay màn hình (ví dụ OBS) cho video demo.

**Tài liệu cần đọc trước**

- `EcoTrace.pdf` (proposal) và bản tóm tắt `EcoTrace_TomTat.docx`, gửi qua nhóm Zalo/Drive.
- [product-ideas.md](./product-ideas.md): vấn đề, giải pháp, đối thủ, rủi ro.
- Rob Fitzpatrick, *The Mom Test*.
- Trang CBAM của Ủy ban châu Âu (đường link có trong phụ lục của EcoTrace.pdf).
