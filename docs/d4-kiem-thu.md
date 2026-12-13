# D4 · Kiểm thử tính chi phí giảm phát thải

Ngày chạy 13/12/2026. Nhánh `D4--Tính-chi-phí-giảm-phát-thải-MACC`, mã nền `284982b`. Đặc tả và cách khởi động nằm trong [kế hoạch D4](huong-dan-agent-d4-tinh-chi-phi-giam-phat-thai-macc.md).

## Kết quả

Spring bổ sung `macc` vào `POST /api/v1/periods/{periodId}/optimizer/plan`. Mỗi cột dùng chi phí VND/tấn và thời gian hoàn vốn của danh mục D1. Độ rộng và mốc tích lũy lấy từ lượng giảm hằng năm của các dòng D3 đã chọn. Dữ liệu mẫu dùng vốn phân bổ đều theo tuổi thọ và chưa chiết khấu.

**Môi trường** Windows, Java 21.0.11, Python 3.13.2, OR-Tools 9.14.6206, Node 20.19.2, PostgreSQL 16.16 và Chromium Playwright. DB thử chạy Flyway với V11 tạo danh mục và V15 cập nhật các số giả định. `MOCK_MODE=true` áp dụng cho các tính năng Gemini trong môi trường thử. D3 giải bằng OR-Tools và D4 tính bằng Spring trên dữ liệu PostgreSQL.

| Bộ kiểm thử | Số ca đạt | Phạm vi |
|---|---:|---|
| Spring | 151 đơn vị, 68 tích hợp | `.\mvnw.cmd -B verify` với JDK 21. PostgreSQL qua Testcontainers. Hai ca mới trong `PlannerIT` dùng PostgreSQL thật và giả lập `PlannerClient`. |
| Python | 385 | `python -B -m pytest -p no:cacheprovider -q tests` trên nhánh D4. `pip check` đạt. Gọi thêm `/ai/plan` trên FastAPI đang chạy và so với fixture, khớp. |
| Frontend | 221 | `npm.cmd test`. Nhóm liên quan đạt 84/84. `npm.cmd run lint` và `npm.cmd run build` đạt. |
| Playwright | 2 | Chromium đạt một ca mô phỏng mạng và một ca xuyên suốt. Ca xuyên suốt kiểm 14 POST thực từ trình duyệt, kèm các phép thử trong mục sau. |

Các lượt tổng kết có 0 lỗi và 0 ca bỏ qua. Lượt Chromium chỉ mô phỏng mạng đã chạy riêng trước khi bật `D3_LIVE`. Python báo cảnh báo OpenTelemetry và Vite báo hai gói trên 500 kB. Trong môi trường thử, Spring Actuator báo SMTP cục bộ chưa sẵn sàng. API lập kế hoạch và toàn bộ các phép kiểm D4 chạy thành công.

## Đối chiếu 14 mức ngân sách trên Chromium

Dùng kỳ năm 2026, 400.000 kWh điện lưới, mái 60 m², 100 bộ đèn, ba động cơ 10 kW và lò dầu 0 tấn hơi/giờ. D2 đã lưu mục tiêu 10% vào 2030. Các cột VFD, LED và mặt trời ghi độ rộng thực tế theo thứ tự xuất hiện, đơn vị t CO₂e/năm. Dấu gạch tương ứng mã vắng trong `macc.bars`. Đáp án độc lập được tính từ số micro-kg và số lượng trong fixture D3.

| Ngân sách (VND) | VFD | LED | Mặt trời | Tổng kỳ vọng | Tổng thực tế | Chênh lệch | Kết quả |
|---:|---:|---:|---:|---:|---:|---:|---|
| 0 | – | – | – | 0 | 0 | 0 | Đạt |
| 299.999 | – | – | – | 0 | 0 | 0 | Đạt |
| 300.000 | – | 0,0668196 | – | 0,0668196 | 0,0668196 | 0 | Đạt |
| 10.000.000 | – | 2,2050468 | – | 2,2050468 | 2,2050468 | 0 | Đạt |
| 17.000.000 | 4,9496 | – | – | 4,9496 | 4,9496 | 0 | Đạt |
| 50.000.000 | 9,8992 | 3,5414388 | – | 13,4406388 | 13,4406388 | 0 | Đạt |
| 80.000.000 | 14,8488 | 6,4146816 | – | 21,2634816 | 21,2634816 | 0 | Đạt |
| 81.000.000 | 14,8488 | 6,68196 | – | 21,53076 | 21,53076 | 0 | Đạt |
| 90.000.000 | 14,8488 | 6,5483208 | 0,80431 | 22,2014308 | 22,2014308 | 0 | Đạt |
| 99.999.999 | 14,8488 | 6,6151404 | 1,60862 | 23,0725604 | 23,0725604 | 0 | Đạt |
| 100.000.000 | 14,8488 | 6,68196 | 1,60862 | 23,13938 | 23,13938 | 0 | Đạt |
| 120.000.000 | 14,8488 | 6,68196 | 3,21724 | 24,748 | 24,748 | 0 | Đạt |
| 176.000.000 | 14,8488 | 6,68196 | 8,0431 | 29,57386 | 29,57386 | 0 | Đạt |
| 200.000.000 | 14,8488 | 6,68196 | 8,0431 | 29,57386 | 29,57386 | 0 | Đạt |

- **Chế độ chi phí thấp nhất**, mục tiêu 10%, đạt 24,748 tấn/năm với 119 triệu đồng và 4 kWp điện mặt trời. Thêm trần 100 triệu đồng trả `INFEASIBLE` và bỏ hai khóa `totals`, `macc`.
- **Mái bằng 0 tại mốc 100 triệu đồng** còn VFD và LED với tổng 21,53076 tấn/năm, tiền dư 19 triệu đồng. Khôi phục mái 60 m² trả lại đủ ba dòng.
- **Độ phân giải hiển thị** 1366×768 ở mốc 100 triệu và 375×812 ở 200 triệu. Màn hình D3 hiện lần lượt 23,14 và 29,57 tấn/năm. JSON giữ số chi tiết.
- **Yêu cầu mạng** trong lượt thao tác là 43 POST kế hoạch, 0 PUT và 0 yêu cầu MACC riêng. Một lần đổi ngân sách độc lập phát sinh đúng 1 POST. Tổng kiểm kê và ràng buộc lưu trong D2 trùng khớp trước và sau lượt thử.
- **Chi phí dương và tiết kiệm bằng 0 hoặc âm** được xác minh trong unit test Java. Ví dụ vốn 40 triệu, tuổi thọ 10 năm, không tiết kiệm và giảm 4 tấn/năm cho 1.000.000 VND/tấn với năm hoàn vốn bỏ trống. Ca lò sinh khối 0,5 tấn hơi/giờ đạt 402 tấn CO₂e/năm trong kiểm thử tích hợp với lựa chọn solver giả.

## Dữ liệu bàn giao cho Vanh

Đọc `readPlanMacc(data)` từ `frontend/src/pages/optimizer/planMacc.ts` với `data` là phản hồi kế hoạch D3 hiện hành. Khi `kind === "ready"`, mỗi hàng có `startTonnes`, `endTonnes` và `costPerTonneCo2eVnd` để đặt hai cạnh và chiều cao cột. `nameVi`, `nameEn`, số lượng, đơn vị, nguồn và cờ giả định được ghép theo mã. `empty` là kế hoạch chưa chọn giải pháp, `infeasible` là mục tiêu chưa có nghiệm, `unavailable` là backend chưa cung cấp MACC, `out-of-range` là số nằm ngoài phạm vi hiển thị và `invalid` là phản hồi bất nhất. Các trạng thái này không có cột để vẽ.

Phản hồi `macc` thu ở mốc 100 triệu đồng.

```json
{
  "status": "READY",
  "bars": [
    {
      "code": "VFD_MOTOR",
      "lifetimeYears": 10,
      "annualReductionTonnes": 14.8488,
      "startTonnes": 0,
      "endTonnes": 14.8488,
      "costPerTonneCo2eVnd": -2619202,
      "simplePaybackYears": 1.16
    },
    {
      "code": "LED_LIGHTING",
      "lifetimeYears": 10,
      "annualReductionTonnes": 6.68196,
      "startTonnes": 14.8488,
      "endTonnes": 21.53076,
      "costPerTonneCo2eVnd": -2513694,
      "simplePaybackYears": 1.52
    },
    {
      "code": "SOLAR_ROOFTOP",
      "lifetimeYears": 25,
      "annualReductionTonnes": 1.60862,
      "startTonnes": 21.53076,
      "endTonnes": 23.13938,
      "costPerTonneCo2eVnd": -2490209,
      "simplePaybackYears": 3.99
    }
  ],
  "totalReductionTonnes": 23.13938
}
```

| Mã | Tên VI | Tên EN | Số lượng trong ca 100 triệu |
|---|---|---|---:|
| `VFD_MOTOR` | Lắp biến tần cho động cơ bơm, quạt | Variable frequency drives for pumps and fans | 3 động cơ × 10 kW |
| `LED_LIGHTING` | Thay đèn huỳnh quang bằng đèn LED | Replace fluorescent lighting with LED | 100 bộ đèn |
| `SOLAR_ROOFTOP` | Điện mặt trời áp mái tự dùng | Rooftop solar for self-consumption | 2 kWp |

Minh chứng cục bộ gồm [JSON của 14 POST](C:/Users/lehuy/AppData/Local/Temp/eco-d4-stack-6fa6959e546944d7a35131e928ae691d/browser-1/optimizer-budget-solves-th-e4beb-ing-and-FastAPI-in-Chromium-chromium/d4-macc-14-budgets.json), [JSON mốc 200 triệu](C:/Users/lehuy/AppData/Local/Temp/eco-d4-stack-6fa6959e546944d7a35131e928ae691d/browser-1/optimizer-budget-solves-th-e4beb-ing-and-FastAPI-in-Chromium-chromium/d4-macc-200m.json), [ảnh desktop](C:/Users/lehuy/AppData/Local/Temp/eco-d4-stack-6fa6959e546944d7a35131e928ae691d/browser-1/optimizer-budget-solves-th-e4beb-ing-and-FastAPI-in-Chromium-chromium/d3-budget-100m.png) và [ảnh màn hình hẹp](C:/Users/lehuy/AppData/Local/Temp/eco-d4-stack-6fa6959e546944d7a35131e928ae691d/browser-1/optimizer-budget-solves-th-e4beb-ing-and-FastAPI-in-Chromium-chromium/d3-budget-200m-mobile.png).

## Hoàng tự kiểm tra

Khởi động các dịch vụ theo [mục 10.2 của đặc tả](huong-dan-agent-d4-tinh-chi-phi-giam-phat-thai-macc.md#102-chạy-hệ-thống-cách-ly). Lệnh dưới tạo tổ chức, kỳ và dữ liệu thử rồi mở [Tối ưu](http://localhost:5173/optimizer). Dùng nút **Resume** trong Playwright Inspector để đến điểm dừng trên trang.

```powershell
Set-Location C:\AI\ecoTraceGlobal\frontend
$env:E2E_BASE_URL = "http://localhost:5173"
$env:D3_LIVE = "1"
npx.cmd playwright test e2e/optimizer-budget.spec.ts --project=chromium --workers=1 --grep "solves the budget plan" --debug
```

Mở **F12 → Network → Fetch/XHR**, lọc `optimizer/plan`. Đổi **Ngân sách thử** từ 100 xuống 50 rồi quay lại 100. Đợi phản hồi mới, kiểm `Payload.budgetVnd=100000000` và mở **Response → macc → bars** để đối chiếu bảng và JSON. Mốc 0 có `bars=[]`. Mốc 200 đạt 29,57386 tấn/năm. Giữ ngân sách 100 và nhập mái 0 để thấy dòng mặt trời biến mất. Màn hình D3 hiển thị tổng làm tròn theo locale.

## Tệp bàn giao

| Phần | Tệp |
|---|---|
| Java sản phẩm | [PlanMacc.java](../backend/src/main/java/com/ecotrace/optimizer/plan/PlanMacc.java), [PlannerDtos.java](../backend/src/main/java/com/ecotrace/optimizer/plan/PlannerDtos.java), [PlannerService.java](../backend/src/main/java/com/ecotrace/optimizer/plan/PlannerService.java) |
| Java kiểm thử | [PlanMaccTest.java](../backend/src/test/java/com/ecotrace/optimizer/plan/PlanMaccTest.java), [PlannerControllerTest.java](../backend/src/test/java/com/ecotrace/optimizer/plan/PlannerControllerTest.java), [PlannerInputsTest.java](../backend/src/test/java/com/ecotrace/optimizer/plan/PlannerInputsTest.java), [PlannerServiceTest.java](../backend/src/test/java/com/ecotrace/optimizer/plan/PlannerServiceTest.java), [PlannerIT.java](../backend/src/test/java/com/ecotrace/optimizer/plan/PlannerIT.java) |
| TypeScript | [planner.ts](../frontend/src/types/planner.ts), [planMacc.ts](../frontend/src/pages/optimizer/planMacc.ts) |
| Vitest | [plan-macc.test.ts](../frontend/src/test/plan-macc.test.ts), [budget-races.test.tsx](../frontend/src/test/budget-races.test.tsx) |
| Chromium | [optimizer-budget.spec.ts](../frontend/e2e/optimizer-budget.spec.ts) |
| Tài liệu | Kế hoạch D4 có từ trước khi sửa mã. Lượt này bổ sung báo cáo này và cập nhật [dòng D4 trong backlog](task-backlog.md#L169). |

## Giới hạn nghiệm thu

Lượt chạy dùng danh mục giả định của V11/V15. Giá và mức tiết kiệm từ báo giá doanh nghiệp cần được xác minh khi thay danh mục. Dữ liệu đầu ra đã sẵn sàng cho biểu đồ của Vanh. Lượt này nghiệm thu phản hồi HTTP và màn hình mô phỏng D3. D4 là phép tính xác định.
