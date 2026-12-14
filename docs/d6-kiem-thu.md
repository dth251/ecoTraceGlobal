# D6 · Kết quả triển khai và kiểm thử

Ngày 14/12/2026 · Nhánh `hoang/d6-plan-explanation` · Nền `89235ec` đã có B7 và D4.

Trên trang **Tối ưu → Mô phỏng ngân sách**, **Giải thích kế hoạch** mở lời diễn giải Việt hoặc Anh cho kết quả đang xem. Spring lấy lại kế hoạch từ dữ liệu của kỳ, lập danh sách điểm nhấn được phép rồi điền số, đơn vị và tên giải pháp vào câu mẫu. Gemini nhận sáu trường quyết định cách trình bày. Khi hai lần tính cho kết quả khác nhau, giao diện yêu cầu tính lại trước khi hiện lời giải thích. Việc chuyển ngôn ngữ hoặc mở lại nội dung đã có không gọi API thêm.

## Kết quả kiểm thử

| Kiểm thử | Kết quả | Phạm vi |
|---|---|---|
| Pytest | 525 đạt, 0 lỗi, 0 bỏ qua | Chạy với SQLite cách ly và `MOCK_MODE=true`. Kiểm tra SDK qua HTTP giả lập. |
| Pytest chọn lọc | 281 đạt | D6, hồi quy bộ giải D3 và giải thích B7. Số này nằm trong 525 ca. |
| Java unit và kiểm tra hợp đồng | 255 đạt, 0 lỗi, 0 bỏ qua | Spring MVC, renderer song ngữ, client HTTP giả lập và bảo toàn dữ liệu đầu vào. |
| Java tích hợp | 74 đạt, 0 lỗi, 0 bỏ qua | PostgreSQL 16 qua Testcontainers. Ba ca D6 xác nhận kỳ đã khóa, cô lập tổ chức và đầu vào thiếu dữ liệu. |
| Vitest | 261 đạt trong 26 file, 0 lỗi | Kiểm tra cạnh tranh yêu cầu, quyền, thiếu dữ liệu, chuyển ngôn ngữ, phản hồi sai và tính lại. |
| TypeScript, ESLint, Vite build | Đạt | Vite cảnh báo dung lượng chunk. |
| Chromium | 4 đạt, 1 bỏ qua có điều kiện, 0 lỗi | Hai ca hồi quy D3/D4, một ca D6 mô phỏng và một ca D6 xuyên suốt với mẫu. Ca Gemini thật bị bỏ qua do cấu hình khóa. |
| API bổ sung | 14/14 mốc, 6 ca tính bổ sung, 4 ca lỗi | FastAPI, Spring, OR-Tools và PostgreSQL thật. Kiểm tra đầy đủ đối tượng kế hoạch giữa hai endpoint và xác nhận cấu hình D2 cùng kiểm kê giữ nguyên sau thử nghiệm. |

Môi trường chạy gồm Windows, JDK 21.0.11, Python 3.13.2, FastAPI 0.165.1, google-genai 3.7.0, OR-Tools 9.14.6206, Node 20.19.2, Chromium Playwright và PostgreSQL 16. Flyway đã chạy cả 17 migration trên database thử.

### Nguồn lời giải thích

| Nguồn | Phép thử thực tế |
|---|---|
| `TEMPLATE` | Dùng mẫu xác định. FastAPI chạy thật ở chế độ mock, Spring và OR-Tools vẫn tính kế hoạch thật với dữ liệu thử. Mốc 100 triệu khớp nguyên văn VI/EN trong fixture. |
| `FALLBACK` | Kiểm tra lỗi nhà cung cấp, timeout, phản hồi sai cấu trúc, mã không được phép và lỗi HTTP bằng test tự động. Chromium mô phỏng xác nhận nhãn dự phòng. Trong stack thật, ép riêng FastAPI D6 trả HTTP 503. Ở mốc 100 triệu, Spring trả `FALLBACK / OUTCOME_FIRST / PAYBACK` với cùng kế hoạch và đúng số. Mốc 0 giữ `TEMPLATE / NOTICE / NONE`. |
| `GEMINI` | Nhánh nhận bố cục và điểm nhấn hợp lệ đã qua test SDK với HTTP giả lập. Lượt kết nối Gemini thật chưa thực hiện do không có khóa phù hợp cho lượt thử cách ly. Khóa từng xuất hiện trong cuộc trò chuyện không được sử dụng. |

## Đối chiếu 14 mốc ngân sách

Kỳ đủ 12 tháng năm 2026, điện lưới 400.000 kWh, kiểm kê 247.480 kg CO₂e. Cấu hình thử gồm mái 60 m², 100 bộ đèn, 3 động cơ × 10 kW, lò hơi dầu 0 tấn/giờ. Mục tiêu đã lưu là giảm 10% vào 2030. Dùng danh mục giả định V15. Với từng mốc, số lô từng mã, vốn, tiết kiệm và mức giảm khớp đáp án độc lập. Kế hoạch gắn với lời giải thích khớp phản hồi của D3, bao gồm cả dữ liệu MACC khi có. [Đáp án D3](../ai-service/tests/fixtures/d3/budgets.json) · [Fixture D6](../ai-service/tests/fixtures/d6/explained-100m.json)

| Ngân sách (VND) | Đầu tư (VND) | Tiết kiệm (VND/năm) | Giảm (tấn CO₂e/năm) | Kết quả |
|---:|---:|---:|---:|---|
| 0 | 0 | 0 | 0 | Đạt, nghiệm rỗng |
| 299.999 | 0 | 0 | 0 | Đạt, nghiệm rỗng |
| 300.000 | 300.000 | 197.964 | 0,0668196 | Đạt |
| 10.000.000 | 9.900.000 | 6.532.812 | 2,2050468 | Đạt |
| 17.000.000 | 17.000.000 | 14.664.000 | 4,9496 | Đạt |
| 50.000.000 | 49.900.000 | 39.820.092 | 13,4406388 | Đạt |
| 80.000.000 | 79.800.000 | 62.996.544 | 21,2634816 | Đạt |
| 81.000.000 | 81.000.000 | 63.788.400 | 21,53076 | Đạt |
| 90.000.000 | 89.900.000 | 65.775.372 | 22,2014308 | Đạt |
| 99.999.999 | 99.700.000 | 68.356.236 | 23,0725604 | Đạt |
| 100.000.000 | 100.000.000 | 68.554.200 | 23,13938 | Đạt |
| 120.000.000 | 119.000.000 | 73.320.000 | 24,748 | Đạt |
| 176.000.000 | 176.000.000 | 87.617.400 | 29,57386 | Đạt |
| 200.000.000 | 176.000.000 | 87.617.400 | 29,57386 | Đạt |

Tại 100 triệu, lời diễn giải hiện **23,14 tấn CO₂e/năm**, **9,35%**, **chưa đạt mục tiêu 10% vào năm 2030**, **hoàn vốn 1,46 năm** và **−2.619.202 đồng/tấn CO₂e** cho biến tần. Tổng giảm trước khi làm tròn là 23,13938 tấn/năm. Con số MACC âm thể hiện khoản tiết kiệm hằng năm lớn hơn vốn đầu tư phân bổ cho một năm.

### Kiểm tra mục tiêu và đầu vào

| Ca | Kết quả thực tế |
|---|---|
| `MIN_COST`, mục tiêu đã lưu 10%, bỏ trần | `OPTIMAL`. Vốn 119 triệu đồng, giảm 24,748 tấn CO₂e/năm, 4 kWp điện mặt trời. Lời giải thích ghi đạt mục tiêu năm 2030. |
| `MIN_COST`, mục tiêu 10%, trần 100 triệu | `INFEASIBLE`, `TEMPLATE/NOTICE/NONE`. Hiện gợi ý kiểm tra trần. Phản hồi không có tổng tiền hay MACC. |
| `MIN_COST`, nhập thẳng 10% | Đạt mục tiêu, trường năm mục tiêu vắng. |
| Mái 0 m², ngân sách 100 triệu | Chọn LED và biến tần, giảm 21,53076 tấn/năm, còn 19 triệu đồng. |
| `EQUIPMENT_ONLY` | Có lưu ý đây là ước tính theo thiết bị, không hiển thị tỷ lệ giảm trên kiểm kê. |
| `PROJECT_MONTHS`, sáu tháng trọn | Có lưu ý quy đổi từ 6 tháng và giới hạn mùa vụ. |
| Sai độ dài kỳ, thiếu kiểm kê hoặc yêu cầu mục tiêu khi chỉ xét thiết bị | HTTP 422, giữ mã lỗi D3 phù hợp. |
| Gửi đối tượng kế hoạch do browser tự dựng | HTTP 400 `VALIDATION_ERROR`. |
| Yêu cầu từ tổ chức khác | HTTP 404. |
| Nghiệm `FEASIBLE` | Qua test Java dùng dữ liệu giả lập, lời giải thích xác nhận tính khả thi và giới hạn chứng minh tối ưu. |

## Cách chạy lại và kiểm tra tay

Dùng PowerShell tại worktree `C:\AI\ecoTraceGlobal-d6`. Dùng stack D6 cách ly trong mục 11 của tài liệu hướng dẫn gốc. Cổng của lượt thử là PostgreSQL `55439`, FastAPI `18001`, Spring `18080` và Vite `15173`. Vite chuyển tiếp `/api` đến Spring. Hãy đợi Flyway chạy xong rồi mới tạo dữ liệu thử.

```powershell
Set-Location C:\AI\ecoTraceGlobal-d6\ai-service
$env:MOCK_MODE = "true"
$env:DATABASE_URL = "sqlite:///" + (Join-Path $env:TEMP ("ecotrace-d6-test-" + [guid]::NewGuid().ToString("N") + ".db")).Replace("\", "/")
& "C:\AI\ecoTraceGlobal\ai-service\.venv\Scripts\python.exe" -B -m pytest -p no:cacheprovider -q tests

Set-Location C:\AI\ecoTraceGlobal-d6\backend
.\mvnw.cmd -B verify

Set-Location C:\AI\ecoTraceGlobal-d6\frontend
npm.cmd test
npm.cmd run lint
npm.cmd run build
$env:E2E_BASE_URL = "http://localhost:15173"
$env:D3_LIVE = "1"
$env:D6_LIVE = "1"
$env:D6_GEMINI = "0"
$d6Evidence = Join-Path $env:TEMP "ecotrace-d6-evidence"
npx.cmd playwright test e2e/optimizer-budget.spec.ts e2e/optimizer-explanation.spec.ts --project=chromium --workers=1 --retries=0 --output $d6Evidence
```

Để kiểm tra tay, chạy riêng ca `D6 live template` bằng `--grep "D6 live template" --debug`. Bấm Resume trong Playwright Inspector để dừng ở mốc 100 triệu. Mở F12 → Network, lọc `optimizer/plan`, rồi bấm **Giải thích kế hoạch**. Kiểm tra nội dung Việt và Anh, thu gọn rồi mở lại. Giảm ngân sách về 50 triệu, bấm giải thích lại và đối chiếu vốn 49.900.000 đồng. Ở mốc 0, kiểm tra thông báo chưa chọn giải pháp. Ca kiểm thử tự động dùng tiếp các thiết lập đầu vào sau điểm dừng, nên chạy lại ca tự động riêng nếu đã thay đổi chúng bằng tay.

Bằng chứng Chromium ghi trong thư mục đầu ra Playwright. `d6-template-desktop.png` và `d6-template-mobile.png` ghi riêng khối giải thích, `d6-template-empty.png` ghi trạng thái nghiệm rỗng, còn `d6-live-budgets.json` ghi số liệu thực đo. Ảnh dùng dữ liệu thử và chỉ chụp khối kết quả.

## Bàn giao cho Vanh

D5 có thể gắn `PlanExplanationPanel` ngay sau kết quả Tối ưu với bốn props `periodId`, `request`, `plan` và `onRefreshPlan`. Truyền đúng request đã dùng cho kế hoạch hiện tại, kể cả khi ở `MIN_COST`. API `POST /api/v1/periods/{periodId}/optimizer/plan/explanation` nhận chính `PlanRequest` và trả `{plan, explanation}`. Giữ thông báo tính lại khi hai kết quả khác nhau. UI có thể dựng từ fixture 100 triệu và các trạng thái `TEMPLATE`, `FALLBACK`, `GEMINI`. Biểu đồ MACC nhận số từ `plan.macc` như D4. [Component](../frontend/src/pages/optimizer/PlanExplanationPanel.tsx) · [Kiểu dữ liệu](../frontend/src/types/planner.ts) · [Fixture](../ai-service/tests/fixtures/d6/explained-100m.json)

## Tệp thay đổi

| Phần | Tệp |
|---|---|
| FastAPI và Gemini | `ai-service/app/{schemas.py,main.py,prompts.py,gemini_client.py,services/optimization.py}` |
| Kiểm thử Python | `ai-service/tests/{test_plan_explanation.py,test_plan_explanation_api.py}` |
| Dữ liệu dùng chung | `ai-service/tests/fixtures/d6/{plan-request.json,choice-request.json,choice-template.json,choice-gemini-stub.json,explained-100m.json}` |
| Spring | `backend/src/main/java/com/ecotrace/optimizer/plan/{PlannerController.java,PlanExplanationDtos.java,PlanExplanationService.java,PlanExplanationClient.java,PlanExplanationRenderer.java}` |
| Kiểm thử Spring | `backend/src/test/java/com/ecotrace/optimizer/plan/{PlannerControllerTest.java,PlanExplanationClientTest.java,PlanExplanationFixture.java,PlanExplanationRendererTest.java,PlanExplanationServiceTest.java,PlanExplanationIT.java}` |
| React | `frontend/src/{api/optimizer.ts,types/planner.ts,i18n/en.json,i18n/vi.json,pages/optimizer/BudgetSimulator.tsx,pages/optimizer/PlanExplanationPanel.tsx,pages/optimizer/planExplanation.ts,pages/optimizer/usePlanExplanation.ts}` |
| Kiểm thử React | `frontend/src/test/{plan-explanation.test.tsx,plan-explanation-races.test.tsx}`, `frontend/e2e/optimizer-explanation.spec.ts` |
| Bàn giao | `docs/d6-kiem-thu.md`, `docs/task-backlog.md` |


