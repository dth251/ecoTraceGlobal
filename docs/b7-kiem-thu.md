# B7 · Kết quả kiểm thử

**Ngày chạy** 13/12/2026 · **Nhánh** `B7-–-AI-giải-thích-đối-chiếu` · **Commit nền** `e38b784`

B7 bổ sung nút **Kiểm tra lại và giải thích** trên Dashboard. Spring tính báo cáo và xác minh file trong đúng tổ chức, xưởng và kỳ. FastAPI tạo lời giải thích Việt–Anh từ dữ kiện đã xác minh. Khi có nhiều cách kiểm tra phù hợp, Gemini chọn mã hành động để FastAPI hiển thị câu tương ứng.

## Môi trường và kết quả

Windows 11, Java 21.0.11, Maven 3.10.0, Python 3.13.2, Node 20.19.2, Docker Desktop với PostgreSQL 16.16 và Chromium do Playwright cài đặt. Lượt này dùng các môi trường Python và Node đã có trên máy. PostgreSQL và kho file của demo được tạo riêng.

| Lệnh hoặc ca kiểm thử | Đạt | Lỗi | Bỏ qua | Phạm vi xác minh |
|---|---:|---:|---:|---|
| `python -m pytest tests -q` | 289 | 0 | 0 | Toàn bộ Python, gồm 73 ca mới cho B7 và HTTP mô phỏng của SDK. |
| `.\mvnw.cmd -B verify`, Surefire | 135 | 0 | 0 | Java unit, hợp đồng JSON hai chiều, xác thực dữ liệu, trường hợp FastAPI trả sai hoặc chậm. |
| `.\mvnw.cmd -B verify`, Failsafe | 65 | 0 | 0 | PostgreSQL thật qua Testcontainers, gồm 3 test B7 kiểm tra phân quyền, dữ liệu và luồng cấp hộ chiếu. Client B7 được giả lập trong lớp IT. |
| `npm.cmd test` | 149 | 0 | 0 | Frontend, gồm 13 ca B7 cho thao tác và phản hồi đến muộn khi đổi kỳ hoặc phiên. |
| `npm.cmd run lint` và `npm.cmd run build` | 2 lệnh | 0 | 0 | TypeScript, ESLint và build Vite. Vite báo cảnh báo kích thước gói. |
| Playwright `B7 mock` | 2 | 0 | 0 | Chromium 1366×768 và 375×812. Mô phỏng HTTP lỗi và thử lại, phím Enter/Tab, VI/EN và URL đúng chứng từ. |
| Playwright `B7 live` | 2 | 0 | 0 | Cùng hai kích thước. React, Spring, PostgreSQL và FastAPI thật, dùng `MOCK_MODE=true`. Mở và tải ảnh gốc của từng file. |
| FastAPI → Gemini với fixture AMBIGUOUS | 1 | 0 | 0 | Gemini 2.5 Flash thật trả `COMPARE_PARTIES`. Phản hồi B7 nguồn `GEMINI`, giữ đúng ba ID, có hướng dẫn VI/EN. |
| Spring → FastAPI chậm 8 giây | 1 | 0 | 0 | HTTP B7 trả 200 sau 6.061 ms, có bốn mục nguồn `BACKEND`. Trạng thái `SKIPPED` và số phép kiểm tra bỏ qua khớp GET gốc. |

## Đáp án đối chiếu với kết quả thực tế

Ca demo tạo bốn PNG tổng hợp bằng canvas và nhập dữ liệu qua API. Kỳ báo cáo là tháng 03/2026. Mỗi lượt Chromium tạo tổ chức thử mới. Mốc trước khi bật phần giải thích đã kiểm tra GET thực trên commit nền.

| Dữ liệu | Kết quả mong đợi | Kết quả thực tế |
|---|---|---|
| Kỳ trống | B3–B6 đều `SKIPPED`. Gợi ý dữ liệu cần bổ sung, danh sách file rỗng. | Khớp ở cả desktop và màn hình hẹp. |
| VD-07 thiếu bên gửi, HD-01 và HD-02 đồng hạng | B5 `WARNING` và `AMBIGUOUS`. Trích VD-07 và hai hóa đơn cần đối chiếu. | Khớp. Cả ba link mở đúng ảnh gốc. Node DOM ảnh có `naturalWidth > 0`. |
| Điền bên gửi An Phú cho VD-07 | B5 `PASSED` và `CONTEXT_MATCH`. Chọn VD-07 với HD-01, lệch 0%, cách 1 ngày. | Khớp. Lời giải thích hiển thị link HD-01 với nhãn hóa đơn đã ghép. |
| Hai hóa đơn nguyên liệu cùng loại, ngày và số lượng | B6 `FAILED` với một nhóm trùng. Trạng thái chung vẫn FAILED sau khi B5 ghép được. | Khớp. B7 giữ kết luận của báo cáo gốc. |

Test báo cáo kiểm tra GET và mỗi POST giải thích bằng nhau khi dữ liệu giống nhau, bỏ trường thời điểm kiểm tra. Test giao diện xác nhận đổi ngôn ngữ giữ nguyên số POST. Lượt thật tại API nội bộ ghi đúng một lần gọi Gemini ở K5, 239 token đầu vào và 39 token đầu ra. FastAPI trả trong khoảng 2,24 giây. Trình duyệt được kiểm tra với câu mẫu của FastAPI. Mẫu qua nhà cung cấp thật được gọi riêng bằng TestClient của FastAPI.

**Điều chỉnh khi chạy thật.** Gemini v1 từ chối thời hạn 4 giây mà SDK gửi lên máy chủ. B7 đặt `X-Server-Timeout: 10` riêng cho lần gọi Gemini, giữ timeout HTTP cục bộ 4 giây và Spring chờ tối đa 6 giây để đọc phản hồi. Mock transport xác nhận các giá trị này và duy nhất một lần gọi. Lượt sau nhận HTTP 200. [Phiên bản API của Gemini](https://aistudio.google.com/api-reference/api-versions)

**Ảnh kiểm thử** Trong `%TEMP%\ecotrace-b7-browser-final`. Mỗi thư mục live có `warning.png` và ảnh ngay sau khi mở `VD-07.png`, `HD-01.png`, `HD-02.png`. Dữ liệu trên ảnh là fixture tổng hợp.

## Chạy lại bằng PowerShell

Dùng ba cửa sổ chạy FastAPI, Spring và Vite như [mục 12.2 của kế hoạch](huong-dan-agent-b7-giai-thich-doi-chieu.md#122-chạy-toàn-hệ-thống-trên-dữ-liệu-thử). Chọn PostgreSQL tạm riêng, giữ cổng 8001, 8080 và 5173. Dùng `MOCK_MODE=true` cho demo dưới đây.

```powershell
Set-Location C:\AI\ecoTraceGlobal\frontend
$env:E2E_BASE_URL = "http://localhost:5173"
$env:B7_LIVE = "1"
npx.cmd playwright test e2e/reconciliation-explanation.spec.ts --project=chromium --workers=1 --output (Join-Path $env:TEMP "ecotrace-b7-browser-final")
```

Muốn thử bằng tay, giữ các dịch vụ trên và chạy demo có cửa sổ.

```powershell
$env:B7_DEMO = "1"
npx.cmd playwright test e2e/reconciliation-explanation.spec.ts --project=chromium --workers=1 --grep "B7 live desktop" --headed
Remove-Item Env:B7_DEMO
```

Trình duyệt thử đăng nhập và mở **Tổng quan → Kiểm tra hồ sơ**. Mở dòng **Có 1/1 vận đơn cần kiểm tra**, bấm các tên file rồi thử chuyển EN. Đổi về VI nếu muốn. Bấm **Resume** trong Playwright Inspector để chương trình điền bên gửi và kiểm tra lại. Ở lần dừng thứ hai, xem VD-07 ghép với HD-01. Dùng nút **Kiểm tra lại và giải thích** nếu muốn chạy lại trong từng trạng thái.

## Các tệp thay đổi

| Phần | Tệp |
|---|---|
| Python | `ai-service/app/main.py`, `schemas.py`, `gemini_client.py` và `services/reconciliation_explanation.py`, `services/reconciliation_templates.py` trong cùng thư mục `app`. |
| Java API và xử lý | `ai/dto/AiDtos.java`, `document/DocumentRepository.java`, `reconciliation/ReconciliationController.java`, `ExplanationDtos.java`, `ExplanationEvidence.java`, `ReconciliationExplanationClient.java` và `ReconciliationExplanationService.java` dưới `backend/src/main/java/com/ecotrace`. |
| React | `api/reconciliation.ts`, `types/domain.ts`, `i18n/en.json`, `i18n/vi.json`, `queries/useReconciliationExplanation.ts`, `pages/dashboard/ReconciliationCard.tsx`, `ReconciliationExplanation.tsx` và `reconciliationEvidence.ts` dưới `frontend/src`. |
| Test Python | `test_reconciliation_explanation.py`, `test_reconciliation_templates.py`, `fixtures/b7/ambiguous.request.json` và `fixtures/b7/ambiguous.response.json` dưới `ai-service/tests`. |
| Test Java | `ExplanationEvidenceTest.java`, `ReconciliationExplanationClientTest.java`, `ReconciliationExplanationServiceTest.java` và `ReconciliationExplanationIT.java` dưới `backend/src/test/java/com/ecotrace/reconciliation`. |
| Test React | `reconciliation-explanation.test.tsx`, `reconciliation-explanation-query.test.tsx` và `fixtures/b7-ambiguous.json` dưới `frontend/src/test`. |
| Playwright | `frontend/e2e/reconciliation-explanation.spec.ts` và `frontend/e2e/fixtures/b7.ts`. |
| Tài liệu | `docs/b7-kiem-thu.md`. Kế hoạch `docs/huong-dan-agent-b7-giai-thich-doi-chieu.md` đã có sẵn khi bắt đầu lượt triển khai. |
