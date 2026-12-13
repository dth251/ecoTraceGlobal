# D3 · Kết quả kiểm thử mô phỏng ngân sách

**Ngày chạy** 13/12/2026 · **Mã nền trước thay đổi** `e1f561c` · **Đặc tả** [D3 · Mô phỏng thay đổi ngân sách](huong-dan-agent-d3-mo-phong-ngan-sach.md)

## Kiểm chứng qua trình duyệt

Chromium gọi React tại [trang Tối ưu](http://localhost:5173/optimizer). Vite chuyển tiếp API sang Spring Boot tại cổng 8080. Spring đọc PostgreSQL thử riêng tại cổng 55433, gọi FastAPI cổng 8001 chạy OR-Tools 9.14.6206. Bộ giải chạy thật. Giá đầu tư, mức tiết kiệm và mức giảm trên từng đơn vị đến từ danh mục giả định V15. Để các chức năng trích xuất khác chạy ở chế độ thử, AI service dùng `MOCK_MODE=true`.

Kỳ thử là năm 2026 với 400.000 kWh điện lưới, tương ứng mức cơ sở 247.480 kg CO₂e/năm. Mái dùng được 60 m², 100 bộ đèn, ba động cơ 10 kW và không xét lò hơi. Ngân sách đã lưu là 100 triệu đồng, mục tiêu giảm 10% vào 2030. Kiểm tra đủ 14 mốc từ fixture, bao gồm ngân sách 0 và chênh lệch 1 đồng ngay dưới 100 triệu.

| Ngân sách | Tổng đầu tư | Tiền dư | Giảm phát thải dự kiến |
|---:|---:|---:|---:|
| 50 triệu | 49,9 triệu | 0,1 triệu | 13.440,6388 kg/năm |
| 100 triệu | 100 triệu | 0 | 23.139,38 kg/năm |
| 120 triệu | 119 triệu | 1 triệu | 24.748 kg/năm |
| 176 triệu | 176 triệu | 0 | 29.573,86 kg/năm |
| 200 triệu | 176 triệu | 24 triệu | 29.573,86 kg/năm |

- `MIN_COST` cần 119 triệu đồng để đạt 10%. Thêm trần 100 triệu trả `INFEASIBLE`.
- Ở 100 triệu, đặt mái về 0 bỏ điện mặt trời và còn dư 19 triệu. Khôi phục mái về 60 chọn lại 2 kWp.
- Kiểm Chromium ở 1366 × 768 và 375 × 812. Kiểm kéo bằng chuột, điều khiển bàn phím, nhập chính xác, đổi VI/EN, bỏ phản hồi đã cũ và mở lại cửa sổ mô phỏng sẵn có.
- Ảnh kiểm thử nằm trong `frontend/test-results/` dưới thư mục testcase `optimizer-budget-solves-th-e4beb-ing-and-FastAPI-in-Chromium-chromium`, gồm `d3-budget-100m.png` và `d3-budget-200m-mobile.png`. Đây là đầu ra cục bộ của Playwright.

## Kết quả tự động

| Bộ kiểm thử | Đạt | Lỗi | Bỏ qua | Môi trường |
|---|---:|---:|---:|---|
| Python toàn bộ `tests` | 385 | 0 | 0 | CPython 3.13.2, OR-Tools thật cho D3. Có 100 bài toán nhỏ đối chiếu bằng duyệt hết ở cả hai mục tiêu và 14 mốc ngân sách mẫu. |
| Spring unit | 124 | 0 | 0 | Maven, 24 test D3. Lượt kiểm riêng HTTP/1.1 đạt 5/5. |
| Spring integration | 39 | 0 | 0 | Docker Testcontainers, dùng PostgreSQL 16. Có 4 test D3. |
| Spring integration bổ sung | 9 | 0 | 0 | PostgreSQL 18.3 cục bộ, database IT riêng. Gồm PlannerIT, OptimizerConstraintIT và AbatementOptionIT. PlannerIT giả lập kết quả gọi Python. |
| Vitest toàn bộ | 93 | 0 | 0 | Node 20.19.2, 27 test D3; chạy lại riêng 4 ca giao diện sau điều chỉnh thông báo trợ năng. |
| Playwright Chromium | 2 | 0 | 0 | Một ca mô phỏng mạng và một ca chạy xuyên suốt trên PostgreSQL 18.3, Java, FastAPI và OR-Tools thật. |

`pip check`, frontend lint và production build đã đạt. Vite cảnh báo một số gói đầu ra lớn hơn 500 kB. Python có một cảnh báo ngừng hỗ trợ từ FastAPI/OpenTelemetry. Khi kiểm tra tích hợp, kết nối JDK được cố định ở HTTP/1.1 để FastAPI nhận đủ body. Bài kiểm thử HTTP xác nhận không gửi yêu cầu nâng cấp giao thức.

Lượt Chromium cuối có **42 POST mô phỏng và 0 PUT** từ trình duyệt. GET cấu hình và tổng kiểm kê trước, sau mô phỏng khớp nhau. Đo trên 20 lần đổi ngân sách, vứt hai lượt khởi động đầu.

| Độ trễ | p50 | p95 |
|---|---:|---:|
| Từ lần nhập cuối đến khi hiện kết quả | 340 ms | 384 ms |
| Riêng POST kế hoạch | 23 ms | 50 ms |

Chưa đối chiếu giá giả định với báo giá chính thức của nhà cung cấp hoặc đo trên môi trường triển khai của doanh nghiệp.

## Cách chạy tay

1. Mở [đăng nhập cho trang Tối ưu](http://localhost:5173/login?next=/optimizer), dùng tài khoản demo cục bộ đã được cấp.
2. Chọn **Xưởng sợi D3**, **Năm 2026** và **Theo kiểm kê năm**. Mái và ngân sách ban đầu lần lượt là 60 m² và 100 triệu đồng.
3. Nhập **100** bộ đèn, **3** động cơ, **10** kW/động cơ, **0** cho lò hơi dầu.
4. Kéo thanh hoặc nhập lần lượt **50**, **100**, **120**, **176**, **200** trong ô triệu đồng. Đối chiếu kết quả với bảng trên. Ở 100 triệu giao diện hiển thị khoảng 23,14 tấn CO₂e giảm mỗi năm.
5. Tải lại trang. Ngân sách hiển thị lại 100 triệu và số thiết bị mô phỏng trở về ban đầu.

Cấu hình và lệnh khởi động đầy đủ nằm ở mục 12 của [đặc tả D3](huong-dan-agent-d3-mo-phong-ngan-sach.md#12-lệnh-powershell-để-chạy-sau-khi-triển-khai). Lượt thử này dùng PostgreSQL 18 cài sẵn và thư mục dữ liệu riêng trên máy Windows. Nhóm phát triển cần cập nhật báo giá thật ở D1 trước khi dùng số liệu cho quyết định đầu tư. Kết quả giới hạn theo điện lưới và dầu cố định, với giả định điện mặt trời sinh ra được tự dùng.

## Lệnh kiểm thử

Chạy từng khối từ thư mục tương ứng trong repo.

```powershell
# ai-service
$env:MOCK_MODE = "true"
$env:DATABASE_URL = "sqlite:///" + (Join-Path $env:TEMP "ecotrace-d3-test.db").Replace("\", "/")
.\.venv\Scripts\python.exe -m pip check
.\.venv\Scripts\python.exe -B -m pytest -p no:cacheprovider -q tests
```

```powershell
# backend
.\mvnw.cmd "-Dtest=Planner*Test,ScenarioSimulatorTest,SolarRuleTest" test
.\mvnw.cmd verify
```

```powershell
# frontend
npm.cmd run lint
npm.cmd test
npm.cmd run build
$env:E2E_BASE_URL = "http://localhost:5173"
$env:D3_LIVE = "1"
npx.cmd playwright test e2e/optimizer-budget.spec.ts --project=chromium --workers=1
```

## Tệp triển khai

| Thư mục | Tệp |
|---|---|
| `ai-service/` | `app/main.py`, `app/schemas.py`, `app/services/planner.py`, `requirements.txt` |
| `ai-service/tests/` | `test_planner.py`, `test_planner_api.py`, `fixtures/d3/budgets.json`, `fixtures/d3/solve-request.json`, `fixtures/d3/solve-response.json` |
| `backend/src/main/java/com/ecotrace/optimizer/plan/` | `PlannerController.java`, `PlannerClient.java`, `PlannerDtos.java`, `PlannerInputs.java`, `PlannerService.java` |
| `backend/src/test/java/com/ecotrace/optimizer/plan/` | `PlannerControllerTest.java`, `PlannerClientTest.java`, `PlannerInputsTest.java`, `PlannerServiceTest.java`, `PlannerIT.java` |
| `frontend/src/` | `api/optimizer.ts`, `types/planner.ts`, `queries/keys.ts`, `pages/optimizer/OptimizerPage.tsx`, `pages/optimizer/BudgetSimulator.tsx`, `pages/optimizer/budgetInput.ts`, `pages/optimizer/useBudgetPlan.ts`, `i18n/vi.json`, `i18n/en.json` |
| `frontend/src/test/` và `frontend/e2e/` | `budget-input.test.ts`, `budget-races.test.tsx`, `budget-simulator.test.tsx`, `optimizer-budget.spec.ts` |
| `docs/` | `d3-kiem-thu.md` |
