# EcoTrace Global

Nền tảng nhập liệu từ chứng từ và file Excel, tính phát thải khí nhà kính (Scope 1, 2, 3), phân bổ dấu chân carbon về sản phẩm phục vụ **CBAM**, đề xuất giảm phát thải và cấp **Hộ chiếu xanh số** (ký số ECDSA P-256 + mã QR) cho doanh nghiệp vừa và nhỏ xuất khẩu.

> **Đang thực hiện:** kế hoạch 3 tuần **07/12 – 26/12/2026**. Mọi thành viên đọc mục [Làm theo kế hoạch](#làm-theo-kế-hoạch) trước khi bắt đầu.

## Tài liệu của nhóm

| File | Nội dung | Ai đọc |
| --- | --- | --- |
| [docs/task-backlog.md](docs/task-backlog.md) | **Kế hoạch chính**: phân vai, lịch 3 tuần của từng người, 44 task, mốc cuối mỗi tuần, rủi ro, bảng so sánh đối thủ | Cả nhóm |
| [docs/kien-thuc-can-tim-hieu.md](docs/kien-thuc-can-tim-hieu.md) | Kiến thức, thư viện, code cần đọc trước khi làm task, chia theo từng người | Cả nhóm |
| [docs/product-ideas.md](docs/product-ideas.md) | Vấn đề, giải pháp, thị trường, mô hình kinh doanh, hướng phát triển, rủi ro | Cả nhóm, nhất là Thạch |
| [docs/tai-lieu-tham-khao.md](docs/tai-lieu-tham-khao.md) | **Toàn bộ tài liệu tham khảo của dự án**: quy định EU và Việt Nam, tiêu chuẩn kiểm kê, nguồn hệ số phát thải, đối thủ, tài liệu kỹ thuật cho từng vai trò | Cả nhóm |
| [docs/nguon-tham-khao-doi-thu.md](docs/nguon-tham-khao-doi-thu.md) | Nguồn tham khảo về đối thủ trong nước và quốc tế (VertZéro, Zeroboard, GreenSwift...) và bối cảnh thị trường, dùng cho task so sánh đối thủ (T5) | Cả nhóm, nhất là Thạch |
| [docs/emission-methodology.md](docs/emission-methodology.md) | Phương pháp tính phát thải và hệ số | Cả nhóm |
| [docs/production-deployment.md](docs/production-deployment.md) | Cấu hình production riêng, secret, bootstrap HTTPS và cấp/gia hạn chứng chỉ khi có VPS/domain | Vanh, Thắng |
| [docs/merkle-verification-api.md](docs/merkle-verification-api.md) | Hợp đồng kiểm tra chứng từ Merkle, trạng thái thu hồi và giới hạn xác minh | Vanh, Thắng |
| [EcoTrace_Global.md](EcoTrace_Global.md) | Tài liệu kỹ thuật đầy đủ: backend, frontend, cơ sở dữ liệu | Thắng, Vanh |
| [ai-service/README.md](ai-service/README.md) | Cách chạy AI service, endpoint, hợp đồng dữ liệu với backend | Khải, Hoàng |
| [ai-service/eval/README.md](ai-service/eval/README.md) | Bộ đánh giá độ chính xác AI | Khải, Hoàng |

Proposal cuộc thi (`EcoTrace.pdf`) và bản tóm tắt tiếng Việt được gửi riêng qua nhóm Zalo/Drive, **không đưa lên repo** vì có thông tin cá nhân của thành viên.

## Thành viên và vai trò

| Thành viên | Vai trò | Phụ trách chính |
| --- | --- | --- |
| **Khải** | AI: độ tin cậy | Độ tin cậy xanh/vàng (Module A), phát hiện bất thường (M2), giám sát chi phí Gemini |
| **Hoàng** | AI: đọc chứng từ và lập kế hoạch | Sửa lỗi đọc số, gợi ý hệ số (M1), AI giải thích đối chiếu, bộ giải MILP (Module D) |
| **Thắng** | Backend | Đối chiếu chéo (Module B), kho hệ số, khóa ký KMS |
| **Vanh** | Giao diện và hạ tầng | Onboarding, thẻ "Kiểm tra hồ sơ", màn hình xanh/vàng, Optimizer, cây Merkle, HTTPS, quên mật khẩu |
| **Thạch** | Thuyết trình và kinh doanh | Chọn ngành, phỏng vấn doanh nghiệp, xin chứng từ thật, so sánh đối thủ, slide, video demo |

Lịch chi tiết từng ngày của mỗi người nằm trong [docs/task-backlog.md](docs/task-backlog.md#lịch-từng-người).

## Làm theo kế hoạch

### Trước ngày 07/12

1. Lấy code mới nhất: `git pull origin main`.
2. Đọc [docs/task-backlog.md](docs/task-backlog.md): tìm tên mình trong mục **Lịch từng người**.
3. Đọc phần của mình trong [docs/kien-thuc-can-tim-hieu.md](docs/kien-thuc-can-tim-hieu.md) (03/12 – 06/12).
4. Chạy được dự án trên máy theo mục [Chạy dự án](#chạy-dự-án) và thử đủ luồng: tải hóa đơn → AI đọc → tính phát thải → cấp hộ chiếu → quét QR.

### Ngày 07/12 (bắt buộc)

- **Thạch** chốt ngành thí điểm (P1).
- **Khải, Hoàng, Thắng** chốt các trường dữ liệu mới giữa `ai-service/app/schemas.py`, `backend/.../ai/dto/AiDtos.java` và `frontend/src/api/ai.ts` (độ tin cậy, cảnh báo bất thường, kết quả đối chiếu). Vanh dựng giao diện trước bằng dữ liệu giả theo định dạng này.

### Quy trình cho mỗi task

1. **Nhận task:** trong `docs/task-backlog.md`, đổi trạng thái task từ `[ ]` thành `[~]`.
2. **Tạo nhánh** từ `main`, đặt tên theo mã task:

   ```bash
   git checkout main
   git pull origin main
   git checkout -b b3-can-bang-vat-chat
   ```

3. **Làm và test:** chạy test của phần mình trước khi commit (xem [Chạy dự án](#chạy-dự-án)).
4. **Commit** nhỏ, ghi rõ mã task:

   ```bash
   git commit -m "feat(backend): B3 kiểm tra cân bằng vật chất"
   ```

   Loại commit: `feat` (tính năng), `fix` (sửa lỗi), `test`, `docs`. Phạm vi: `backend`, `frontend`, `ai-service`, `docs`.

5. **Push và mở Pull Request** vào `main`:

   ```bash
   git push -u origin b3-can-bang-vat-chat
   ```

   Trong mô tả PR ghi: mã task, đã làm gì, đã test thế nào.

6. **Review:** ít nhất một người khác xem trước khi merge.

   | Phần thay đổi | Người review |
   | --- | --- |
   | `ai-service` | Khải và Hoàng review chéo cho nhau |
   | `backend` | Vanh |
   | `frontend`, `infra` | Thắng |
   | Thay đổi hợp đồng dữ liệu | Người phụ trách cả hai phía |

7. **Xong task:** sau khi merge, đổi trạng thái thành `[x]` trong `docs/task-backlog.md`.

### Họp và báo cáo

- **Tối Thứ Bảy hằng tuần:** họp ngắn, so với mốc cuối tuần trong `task-backlog.md`.
- **Trễ quá 2 ngày** so với lịch: báo ngay trong nhóm để chia lại việc.
- Nếu cả nhóm bị trễ, hoãn task theo thứ tự: K4 → K6 → G4 → D4 → B10.

### Quy tắc chung

- **Không commit** file `.env`, khóa ký (`*.pem`, `*.key`), chứng từ thật của doanh nghiệp hay thông tin cá nhân.
- Chứng từ thật phải che tên, mã số thuế, giá trước khi đưa vào `ai-service/eval/`.
- Mọi chữ mới trên giao diện phải có đủ tiếng Việt và tiếng Anh (`frontend/src/i18n/`).
- Migration cơ sở dữ liệu mới đánh số tiếp từ `V8`; báo nhóm trước khi tạo để tránh trùng số.
- Không push thẳng lên `main`, trừ khi chỉ sửa tài liệu.

## Cấu trúc thư mục

```text
ecotrace-global/
├── EcoTrace_Global.md        # Tài liệu kỹ thuật đầy đủ (Backend + Frontend + DB)
├── docker-compose.yml        # PostgreSQL 16, MinIO, backend, frontend
├── .env.example              # Biến môi trường mẫu
├── Makefile                  # Lệnh phát triển nhanh
├── .github/workflows/        # CI cho backend và frontend
├── backend/                  # Java 21 + Spring Boot 3.5 (modular monolith)
├── frontend/                 # React 18 + TypeScript + Vite + Tailwind CSS
├── ai-service/               # Python + FastAPI + Gemini: đọc chứng từ, phân loại, bộ đánh giá
├── data/                     # Hệ số phát thải CSV mẫu
├── scripts/                  # generate_signing_key.sh, seed_demo_data.sh
├── docs/                     # Kế hoạch, kiến thức cần tìm hiểu, phương pháp tính, ý tưởng sản phẩm
└── infra/                    # Cấu hình Nginx / deploy
```

## Chạy dự án

### 1. Khởi động PostgreSQL + MinIO

```bash
docker compose up -d postgres minio minio-init
```

### 2. Chạy Backend (cổng `8080`, context path `/api/v1`)

```bash
cd backend
./mvnw spring-boot:run
# Swagger UI: http://localhost:8080/api/v1/swagger-ui.html
# OpenAPI JSON: http://localhost:8080/api/v1/v3/api-docs
```

Chạy kiểm thử backend:

```bash
cd backend
./mvnw test      # Unit test (không cần Docker)
./mvnw verify    # Unit test + Integration test (Testcontainers PostgreSQL)
```

### 3. Chạy AI service (cổng `8001`)

```bash
cd ai-service
python -m venv .venv
.venv\Scripts\activate          # Windows; macOS/Linux: source .venv/bin/activate
pip install -r requirements.txt
# Sao chép .env.example thành .env và điền GEMINI_API_KEY
run.bat                          # Swagger: http://localhost:8001/docs
```

Chạy kiểm thử và bộ đánh giá: `pytest` và xem [ai-service/eval/README.md](ai-service/eval/README.md).

### 4. Chạy Frontend (cổng `5173`, proxy `/api` → `localhost:8080`)

```bash
cd frontend
npm install
npm run dev
```

Kiểm tra type, lint, test và build frontend:

```bash
cd frontend
npm run lint
npm test
npm run build
```
