# D3 · Mô phỏng thay đổi ngân sách cho EcoTrace Global

**Chủ nhiệm vụ** Hoàng · **Tuần 3** 21–26/12/2026 · **Mốc đối chiếu mã nguồn** `b21beaf` · **Trạng thái** Đặc tả để triển khai, chưa phải báo cáo kết quả chạy ứng dụng.

> Trên trang **Tối ưu**, chủ xưởng kéo ngân sách từ 50 lên 100 rồi 200 triệu đồng. Mỗi lần dừng kéo, họ thấy ngay nên thay bao nhiêu bộ đèn, nâng cấp mấy động cơ, lắp bao nhiêu điện mặt trời, chi bao nhiêu, còn dư bao nhiêu và dự kiến giảm được bao nhiêu CO₂e mỗi năm. Khi hết thiết bị có thể nâng cấp, tăng ngân sách sẽ không làm kết quả tăng thêm.

**Lệnh giao việc cho agent.** Đọc hết tài liệu này, kiểm tra nhánh đang làm, triển khai lần lượt các bước ở mục 2, chạy các ca mục 10–12 và bàn giao theo mục 13. Tự thực hiện các bước có thể làm trong repo. Các bảng số trong mục 9 là đáp án kiểm thử. Không chép các con số đó vào mã chạy thật. Giữ nguyên nhánh, index Git và mọi thay đổi có sẵn. Chỉ commit hoặc push khi Hoàng yêu cầu. Dùng tổ chức thử riêng.

**Đọc nhanh theo vai trò**

| Cần làm | Đọc trước |
|---|---|
| Hoàng kiểm tra phạm vi và chạy demo | [Quyết định](#1-phạm-vi-đã-quyết-định) · [Bảng đáp án](#92-bảng-kỳ-vọng-khi-kéo) · [Demo](#11-tạo-dữ-liệu-chạy-xuyên-suốt-và-demo) |
| Agent viết Python và Java | [Thứ tự triển khai](#2-đọc-gì-và-sửa-gì-theo-thứ-tự) · [API công khai](#4-hợp-đồng-giữa-react-và-spring) · [Bộ giải](#5-giao-tiếp-spring--fastapi-và-cách-giải) · [Kết quả](#6-phản-hồi-công-khai-phép-tính-và-lỗi) |
| Agent nối giao diện | [Màn hình](#7-màn-hình-tối-ưu) · [Kéo nhanh](#8-tránh-hiển-thị-nhầm-kết-quả-khi-kéo-nhanh) |
| Agent nghiệm thu | [Các ca test](#10-ma-trận-kiểm-thử-bắt-buộc) · [PowerShell](#12-lệnh-powershell-để-chạy-sau-khi-triển-khai) · [Bàn giao](#13-điều-kiện-hoàn-thành-và-bàn-giao) |

## 1. Phạm vi đã quyết định

| Hạng mục | Quyết định |
|---|---|
| Ý tưởng được chọn | **Ý tưởng 2.** Một thanh kéo, một ô nhập chính xác và một kế hoạch ứng với giá trị hiện tại. Thay đổi ngân sách phải giải lại bài toán. Không nội suy từ hai kết quả gần nhất. |
| D3 cốt lõi | Hỗ trợ hai mục tiêu ở API. `MAX_REDUCTION` tối đa hóa lượng giảm trong ngân sách. `MIN_COST` tìm chi phí đầu tư thấp nhất để đạt mục tiêu. Giao diện lần này chỉ gọi `MAX_REDUCTION`. |
| Phạm vi của Hoàng | Bộ giải Python, hợp đồng dữ liệu, kết nối Java có kiểm soát quyền, phần React tối thiểu để chạy được thanh kéo, kiểm thử và hướng dẫn chạy. Thắng phụ trách dữ liệu D1/D2, Vanh có thể tái dùng thành phần này khi hoàn thiện D5. |
| Dữ liệu | Đọc giá, mức giảm và giới hạn từ PostgreSQL qua Spring. Số thiết bị khả dụng nhập ngay trên màn hình cho lần mô phỏng. Không thêm bảng, sửa migration hay ghi đè cấu hình D2. |
| Tương thích | Giữ `/ai/optimize`, `/ai/estimate`, `/scenarios/simulate`, nút tạo gợi ý và cửa sổ mô phỏng cũ. Giữ cả các import và route M2, B5 nếu có trên nhánh. |
| Ngoài phạm vi | Không thêm ba kế hoạch song song, tự đề nghị tăng ngân sách khi không đạt mục tiêu, biểu đồ MACC D4, phần diễn giải D6, form lưu D2, huấn luyện mô hình, gọi Gemini, mua thiết bị, lưu hay phê duyệt kế hoạch. |
| Chế độ vận hành | Mọi kết quả là ước tính cho **một năm vận hành**. Ghi rõ số liệu giả định và nguồn. Không thay báo cáo kiểm kê, không trừ trực tiếp vào lượng phát thải đã tính. |

**Từ ngữ dùng trong tài liệu.** D1 là danh mục giải pháp. D2 là giới hạn đã lưu cho nhà máy. Mức cơ sở là phát thải trước đầu tư. Một “bước đầu tư” là đơn vị nhỏ nhất được phép chọn, ví dụ một động cơ 10 kW. `kWp` là công suất đỉnh của hệ điện mặt trời. `t/h` là tấn hơi mỗi giờ. Chi phí đầu tư là khoản chi ban đầu. Hoàn vốn đơn giản bằng đầu tư chia cho tiết kiệm mỗi năm, chưa xét lãi suất, bảo trì bổ sung hay biến động giá.

## 2. Đọc gì và sửa gì theo thứ tự

Từ gốc repo, chạy `git status --short --branch`, `git log -1 --oneline`, `git ls-files -u`. Lưu danh sách thay đổi có sẵn. Kiểm tra `rg -n "optimizer-constraints|optimizer/plan|ai/plan|class Planner|BudgetSimulator" backend/src ai-service/app frontend/src` để tránh tạo trùng khi nhận thêm code từ nhóm. Nếu đã có phần tương đương, mở rộng tại chỗ, giữ một nguồn triển khai cho mỗi chức năng. Nếu có dấu xung đột ở file cần đụng, giữ nguyên công việc không liên quan, ghi rõ chỗ bị chặn và tiếp tục các phần độc lập.

Đọc [phân công D1–D6](task-backlog.md#L165), [kế hoạch D3](ke-hoach-hoang.md#L160), [dữ liệu dệt may](du-lieu-det-may.md#L65), [V11](../backend/src/main/resources/db/migration/V11__abatement_options.sql), [V12](../backend/src/main/resources/db/migration/V12__facility_optimizer_constraint.sql) và [V15](../backend/src/main/resources/db/migration/V15__textile_pilot_factors_and_options.sql). V15 cập nhật các dòng còn đánh dấu giả định. Luôn lấy dữ liệu đang lưu, kể cả khi nó khác bảng mẫu. Nếu bản clone không có tài liệu cá nhân `ke-hoach-hoang.md`, tiếp tục theo đặc tả này cùng backlog và mã nguồn.

| Bước | File cần đọc hoặc tạo | Kết quả để đi tiếp |
|---|---|---|
| 1. Khóa đầu vào | [AbatementOptionDto.java](../backend/src/main/java/com/ecotrace/optimizer/option/AbatementOptionDto.java), [OptimizerConstraintService.java](../backend/src/main/java/com/ecotrace/optimizer/constraint/OptimizerConstraintService.java), [SummaryService.java](../backend/src/main/java/com/ecotrace/calculation/SummaryService.java) | Tạo fixture dùng chung tại `ai-service/tests/fixtures/d3/` gồm `solve-request.json`, `solve-response.json` và `budgets.json` theo mục 5, 9. Dùng trong test, không đọc fixture khi chạy ứng dụng. |
| 2. Viết test Python trước | `ai-service/tests/test_planner.py` và `test_planner_api.py` | Ghi lại test thất bại trước khi có code. Dựng bộ duyệt hết tổ hợp nhỏ độc lập để so với bộ giải. |
| 3. Viết bộ giải | Thêm `ortools==9.14.6206` vào [requirements.txt](../ai-service/requirements.txt). Tạo `app/services/planner.py`, thêm lớp `Planner*` trong [schemas.py](../ai-service/app/schemas.py) và route trong [main.py](../ai-service/app/main.py). Đường dẫn `app/` thuộc `ai-service/`. | Test toán và HTTP qua FastAPI đều đạt khi không có API key. Giữ [optimization.py](../ai-service/app/services/optimization.py) nguyên vẹn. |
| 4. Nối backend | Dưới `backend/src/main/java/com/ecotrace/optimizer/plan/` tạo `PlannerController.java`, `PlannerDtos.java`, `PlannerInputs.java`, `PlannerClient.java`, `PlannerService.java`. | Controller nhận request. Inputs đọc D1, D2, kỳ và mức cơ sở. Client gọi Python. Service kiểm tra kết quả, tính tổng và tạo phản hồi. DTO nội bộ và công khai tách riêng. |
| 5. Nối giao diện | Dưới `frontend/src/` sửa [api/optimizer.ts](../frontend/src/api/optimizer.ts), [queries/keys.ts](../frontend/src/queries/keys.ts), [OptimizerPage.tsx](../frontend/src/pages/optimizer/OptimizerPage.tsx), `i18n/vi.json`, `i18n/en.json`. Tạo `types/planner.ts`, `pages/optimizer/BudgetSimulator.tsx`, `pages/optimizer/useBudgetPlan.ts`, `pages/optimizer/budgetInput.ts`. | Kéo, nhập chính xác, đổi xưởng, đổi kỳ, lỗi mạng và phản hồi sai thứ tự đều hoạt động đúng. |
| 6. Tích hợp | Test Java, Vitest và Playwright ở mục 10. Bổ sung `docs/d3-kiem-thu.md` cho lệnh chạy, dữ liệu, ảnh và kết quả đo. | Có bằng chứng riêng cho test giả lập, bộ giải thật, DB thật và trình duyệt. Không sửa README hay CI ngoài nhu cầu của D3. |

## 3. Luồng dữ liệu và quyền truy cập

```text
/optimizer → useCurrentContext() lấy đúng xưởng và kỳ
           → GET /api/v1/facilities/{facilityId}/optimizer-constraints
           → người dùng nhập thiết bị và kéo ngân sách
           → đợi yên 300 ms
           → POST /api/v1/periods/{periodId}/optimizer/plan
               Spring kiểm tra quyền và quan hệ kỳ – xưởng
               Spring đọc các đầu vào trong một lần đọc nhất quán
               Spring → POST /ai/plan → Python giải → số bước đã chọn
               Spring kiểm tra lại và tính số tiền, mức giảm, hoàn vốn
           ← một kết quả cho đúng kỳ, đúng xưởng và đúng ngân sách
```

- Dùng [api/client.ts](../frontend/src/api/client.ts) với `api<T>`, `json` và `signal`. Đường dẫn trong TypeScript bỏ `/api/v1` vì client đã có `BASE`. Trình duyệt chỉ gọi Spring qua proxy sẵn có. Không thêm CORS, không chuyển JWT sang Python.
- `PlannerController` dùng `@PostMapping("/periods/{periodId}/optimizer/plan")` và `@PreAuthorize("hasAnyRole('OWNER','EDITOR')")` như [OptimizerController](../backend/src/main/java/com/ecotrace/optimizer/OptimizerController.java). Chỉ hiển thị điều khiển cho hai role này. `VIEWER` và `SYSTEM_ADMIN` chỉ xem phần cũ. Không dựa riêng vào `canEdit` vì UI hiện xếp admin cao hơn editor.
- Gọi `OrganizationService.requirePeriod(periodId)`, kiểm tra `period.getFacilityId().equals(request.facilityId())`. Sai xưởng hoặc sai tổ chức trả `404 NOT_FOUND` trước khi đọc danh mục hay gọi Python. `OptimizerConstraintService.get(facilityId)` xác nhận quyền trên xưởng. Cho phép mô phỏng cả kỳ `LOCKED` vì không ghi dữ liệu.
- `PlannerInputs.load` đặt trên bean riêng, `@Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)`. Lấy `AbatementOptionRepository.findAllByOrderByCodeAsc()` rồi `AbatementOptionDto.from` như `GET /optimizer/options`. Không gọi HTTP trở lại chính backend. Đóng giao dịch trước khi gọi FastAPI. Không gọi `calculatePeriod`, `generate`, `save`, `PUT` hay sửa số kiểm kê.
- `PlannerClient` dùng [AiServiceProperties](../backend/src/main/java/com/ecotrace/config/AiServiceConfig.java) và `RestClient` riêng theo mẫu [ShipmentMatchClient](../backend/src/main/java/com/ecotrace/reconciliation/ShipmentMatchClient.java). Kết nối tối đa 1 giây, chờ đọc 3 giây, không tự thử lại. Tôn trọng `enabled`. Không gửi tên doanh nghiệp, chứng từ, ID, ghi chú, tiền tiết kiệm hay giá trị không cần cho tính toán. Không ghi nội dung request, token, khóa hoặc giá thật vào log.
- Mỗi lần POST đọc lại cấu hình. Không cache phương án xuyên người dùng. Không giữ kết quả giữa các lần mở trang. Đặt `Cache-Control: no-store` cho phản hồi kế hoạch. Luồng D3 không dùng cache Gemini hoặc chế độ mock của trích xuất hóa đơn.

## 4. Hợp đồng giữa React và Spring

### 4.1. Yêu cầu công khai

`POST /api/v1/periods/{periodId}/optimizer/plan` dùng `Content-Type: application/json`. ID mẫu dưới đây phải thay bằng ID của xưởng thuộc kỳ đang test.

```json
{
  "facilityId": "11111111-1111-4111-8111-111111111111",
  "mode": "MAX_REDUCTION",
  "budgetVnd": 100000000,
  "basis": "INVENTORY",
  "roofAreaM2": 60,
  "ledCount": 100,
  "motorCount": 3,
  "motorKwEach": 10,
  "oilBoilerTph": 0
}
```

| Trường | Kiểu, giới hạn và cách xử lý đã chốt |
|---|---|
| `facilityId`, `mode`, `basis` | Bắt buộc. UUID hợp lệ, đúng một trong hai mục tiêu và một trong ba cách dùng mức cơ sở ở mục 4.3. |
| `budgetVnd` | Số nguyên 0 đến 10.000.000.000.000 đồng. Bắt buộc với `MAX_REDUCTION`. D2 chỉ điền giá trị ban đầu cho thanh kéo. Khi mô phỏng được vượt ngân sách D2 và phải hiện cảnh báo. Số 0 là giới hạn thật. |
| `targetReductionPct` | Riêng `MIN_COST`, số lớn hơn 0 đến 100, tối đa hai chữ số thập phân, ví dụ `10` nghĩa là 10%. Khi bỏ trống lấy `targetReductionPct` D2. Nếu cả hai thiếu, trả `422 TARGET_REQUIRED`. Trong chế độ này `budgetVnd` là trần tùy chọn, bỏ trống nghĩa là không áp trần vốn. Không tự lấy ngân sách D2. |
| `roofAreaM2` | Tùy chọn, 0 đến 1.000.000 m², tối đa hai chữ số thập phân. Khi không truyền lấy mái D2. Khi cả hai có giá trị, lấy số nhỏ hơn. Khi cả hai trống, bỏ điện mặt trời kèm cảnh báo. Không giả định mái vô hạn. |
| `ledCount` | Số nguyên 0–1.000.000, số **bộ đèn** còn có thể thay. |
| `motorCount`, `motorKwEach` | Số động cơ giống nhau 0–10.000, công suất mỗi chiếc 0–10.000 kW, tối đa một chữ số thập phân. Cả hai bằng 0 hoặc cùng dương. Không tính một phần động cơ. |
| `oilBoilerTph` | 0–1.000 t/h, tối đa một chữ số thập phân. 0 nghĩa là không xét. Số dương xác nhận một lò hơi chạy dầu diesel có thể chuyển đổi trọn bộ. Không suy ra có lò hơi từ hóa đơn dầu. |

Bốn trường thiết bị bắt buộc, nhập rõ số 0 nếu không xét. Các trường tùy chọn nhận `null` tương đương thiếu. Từ chối khóa lạ, giá trị tiền dạng chuỗi, boolean thay số, số ngoài giới hạn, số thập phân vượt độ chính xác, trường mục tiêu gửi nhầm vào `MAX_REDUCTION`. Chỉ cấu hình kiểm tra nghiêm cho endpoint này. Dùng bộ giải mã Jackson cục bộ đọc số qua `BigDecimal`, không cho ép kiểu số sang int khi có phần lẻ, rồi kiểm tra DTO bằng Jakarta Validation. Không đổi cấu hình Jackson toàn ứng dụng. Không nhận giá, lượng giảm, hệ số, mức cơ sở hay danh sách phương án do trình duyệt gửi.

Ví dụ gọi `MIN_COST` bằng chính body trên, đổi `mode` thành `"MIN_COST"`, thêm `"targetReductionPct": 10` và **bỏ** `budgetVnd`. Kết quả theo mẫu mục 9 là 119 triệu. Giữ trần 100 triệu thì phải trả `INFEASIBLE`. Không tự chạy thêm bài toán thứ hai để khuyến nghị tăng ngân sách.

### 4.2. Từ dữ liệu D1 đến bước đầu tư

Dùng số ở D1 theo đúng `unit`. Tính số lượng thực `units = lots × unitsPerLot`. Mỗi dòng chỉ có một biến nguyên `lots`. Xét tối đa bốn mã sau, sắp tăng dần theo mã ASCII. Loại mã chưa hỗ trợ và trả cảnh báo có mã liên quan.

| Mã D1 | Hạng mục và đơn vị D1 | `unitsPerLot` | Trần số bước ban đầu |
|---|---|---:|---:|
| `BIOMASS_BOILER` | `STATIONARY_FUEL`, `t/h hơi` | `oilBoilerTph` | 1 khi công suất dương, nếu không bỏ dòng |
| `LED_LIGHTING` | `ELECTRICITY`, `bộ đèn` | 1 | `ledCount` |
| `SOLAR_ROOFTOP` | `ELECTRICITY`, `kWp` | 1 | Làm tròn xuống diện tích mái hữu dụng chia `constraintPerUnit` |
| `VFD_MOTOR` | `ELECTRICITY`, `kW động cơ` | `motorKwEach` | `motorCount` khi có thiết bị, nếu không bỏ dòng |

- Nếu `maxUnits` D1 có giá trị, trần cuối cùng là giá trị nhỏ hơn giữa trần ban đầu và `floor(maxUnits / unitsPerLot)`. `maxUnits=0` loại phương án. `null` bỏ riêng giới hạn D1. Không đặt số lượng tối đa tùy ý. Mái dùng `constraintType=ROOF_AREA_M2` và `constraintPerUnit>0` từ D1. Ba mã còn lại phải có hai trường tài nguyên trống như V11.
- Kiểm tra mã trùng, sai đơn vị hoặc hạng mục, chi phí âm, mức giảm âm, trần âm, thiếu giá trị bắt buộc, kiểu tài nguyên sai, tuổi thọ không dương. Trả `422 INVALID_CATALOG` cho các lỗi này. Không tự sửa D1. Loại dòng có mức giảm bằng 0 với cảnh báo. Cho phép đầu tư 0 đồng và tiết kiệm âm hoặc bằng 0.
- Dùng `capexPerUnitVnd`, `annualSavingPerUnitVnd` và `annualCo2eReductionKgPerUnit` nhân số đơn vị thực. Không nhân số động cơ hai lần, không nhân lại hệ số lưới, không chia chi phí cho tuổi thọ khi xét ngân sách. Kèm `assumption`, `assumptions` và `source` của từng dòng được chọn. D1 rỗng trả `422 EMPTY_CATALOG`.

### 4.3. Mức phát thải cơ sở và chống tính trùng

Dữ liệu D1 là **theo năm**. Không so sánh số giảm cả năm với tổng một tháng. Dùng kỳ đang chọn, không lấy lô AI trên trình duyệt. Kết quả chỉ phản ánh các nguồn đã ghi nhận trong kỳ. Có bản ghi cho mọi hoạt động chưa chứng minh doanh nghiệp khai báo hết chứng từ.

| `basis` | Khi dùng | Quy tắc |
|---|---|---|
| `INVENTORY` | Kỳ đủ 12 tháng tròn | Bắt đầu ngày 1 và `endDate.plusDays(1) == startDate.plusMonths(12)`, so bằng `LocalDate.equals`. Dùng số đã tính. |
| `PROJECT_MONTHS` | Người dùng chủ động chọn quy đổi kỳ gồm 1–11 tháng tròn | Cùng quy tắc ngày đầu và ngày cuối, với `n` tháng thay vì 12. Nhân từng tổng với `12/n` bằng số thập phân. Luôn hiện “Ước tính năm từ n tháng, chưa xét mùa vụ”. |
| `EQUIPMENT_ONLY` | Chỉ xem tiềm năng thiết bị, kể cả khi kỳ chưa có dữ liệu | Chỉ `MAX_REDUCTION`. Bỏ các trần phát thải theo nguồn. Không hiển thị tỷ lệ, phát thải còn lại hoặc kết luận đạt mục tiêu. Luôn hiện rõ “Chưa đối chiếu mức tiêu thụ thực tế”. Không âm thầm chuyển sang chế độ này khi dữ liệu lỗi. |

Với hai cách có kiểm kê, gọi `SummaryService.getSummary(periodId)`. Kiểm tra tập ID từ `ActivityRepository.findAllByOrganizationIdAndPeriodIdOrderByActivityDateDesc` với `TenantContext.organizationId()` và `EmissionRecordRepository.findAllByActivityDataIdIn` trong cùng giao dịch. Yêu cầu mỗi hoạt động có đúng một bản ghi, không bản ghi âm, có hoạt động và `totalCo2eKg > 0`. Trả `422 BASELINE_UNAVAILABLE` nếu thiếu hoặc chưa tính đủ. Sai độ dài kỳ trả `422 INVALID_PERIOD_BASIS`. Không tự chạy tính lại.

- `baselineKg` là `totalCo2eKg` của toàn kỳ đã quy về năm, gồm cả nguồn khác. Dùng toàn bộ `topSources` vì [SummaryService](../backend/src/main/java/com/ecotrace/calculation/SummaryService.java) hiện trả đủ các nguồn. Có test kiểm tra tổng `topSources` bằng `totalCo2eKg`, nếu lệch trả `BASELINE_UNAVAILABLE`.
- Trần `GRID` lấy tổng `ELECTRICITY` với `subCategory` là `GRID` hoặc trống theo [ElectricityCalculator](../backend/src/main/java/com/ecotrace/calculation/calculators/ElectricityCalculator.java). Trần `DIESEL` chỉ lấy `STATIONARY_FUEL/DIESEL`. Không có nguồn thì trần bằng 0. Không dùng tổng Scope 2 vì có thể bao gồm hơi mua ngoài. Cộng từng nhóm trước khi quy năm, lấy xuống 6 chữ số thập phân theo kg.
- Tổng mức giảm của LED, biến tần và mặt trời cùng bị chặn bởi một trần điện. Lò hơi bị chặn bởi trần dầu cố định. Đây là giới hạn theo nguồn, chưa mô hình hóa theo giờ hoặc phần điện mặt trời bán ra. Luôn ghi trong phần giả định rằng ước tính coi sản lượng điện mặt trời được tự dùng.
- Mức cần đạt `ceil(baselineKg × targetReductionPct / 100 × 1_000_000)` tính bằng phần triệu kg. Chỉ làm tròn lên ở bước cuối. D2 `targetYear` để hiển thị bên cạnh mục tiêu D2, không nhân thêm số năm. Ở `MAX_REDUCTION` chỉ so sánh với mục tiêu D2 nếu có cả tỷ lệ, năm và mức cơ sở. Không biến mục tiêu đó thành điều kiện bắt buộc.

## 5. Giao tiếp Spring → FastAPI và cách giải

### 5.1. Yêu cầu nội bộ

Tạo `POST /ai/plan` là route `def` đồng bộ của FastAPI, có `response_model`. Hợp đồng nội bộ dùng snake_case và số nguyên. Ánh xạ bằng `@JsonProperty` trên các record Java. Python dùng Pydantic v2, `ConfigDict(extra="forbid", strict=True)` và kiểm tra chéo bằng `model_validator`. Ví dụ hoàn chỉnh cho `solve-request.json` ở mốc 100 triệu, tương ứng mục 9.

```json
{
  "mode": "MAX_REDUCTION",
  "budget_milli_vnd": 100000000000,
  "caps_micro_kg": {"GRID": 247480000000, "DIESEL": 0},
  "options": [
    {"code": "LED_LIGHTING", "pool": "GRID", "limit": 100, "cost_milli_vnd": 300000000, "reduction_micro_kg": 66819600},
    {"code": "SOLAR_ROOFTOP", "pool": "GRID", "limit": 10, "cost_milli_vnd": 9500000000, "reduction_micro_kg": 804310000},
    {"code": "VFD_MOTOR", "pool": "GRID", "limit": 3, "cost_milli_vnd": 17000000000, "reduction_micro_kg": 4949600000}
  ]
}
```

- `budget_milli_vnd` bằng ngân sách × 1.000. `cost_milli_vnd` bằng giá D1 **mỗi bước** × 1.000. `reduction_micro_kg` là kg giảm mỗi bước × 1.000.000. Java dùng `BigDecimal` và `longValueExact()`, không chuyển qua `double`. Dữ liệu V11 có giá 2 số lẻ, mức giảm 4 số lẻ và công suất thiết bị cho phép 1 số lẻ. Các hệ số trên biểu diễn chính xác các tích này.
- `caps_micro_kg` có đúng hai khóa, giá trị ≥ 0. Bỏ cả trường khi `EQUIPMENT_ONLY`. `target_micro_kg` là số dương bắt buộc cùng hai trần khi `MIN_COST`, bỏ khi `MAX_REDUCTION`. Chỉ `MIN_COST` được bỏ `budget_milli_vnd`. Hợp đồng nội bộ khi thiếu trường tùy chọn chấp nhận cả `null`. Mảng `options` chỉ gửi dòng có trần > 0 và mức giảm > 0.
- Giới hạn 1–4 mã duy nhất, đúng tập mã mục 4.2. `pool` chỉ là `GRID` với ba giải pháp điện, `DIESEL` với lò hơi. `limit` từ 1 đến 1.000.000. Giá không âm. Từ chối giá trị vô hạn, dạng chuỗi, bool hay float ở trường nguyên. Dùng `BigInteger` ở Java và `int` ở Python để kiểm tra trước khi đưa vào solver. Mỗi hệ số, vế phải, tổng `Σ limit × cost` và `Σ limit × reduction` không vượt `10^18` theo đơn vị nội bộ. Quá giới hạn trả `422 PLANNER_RANGE` phía Spring. Dữ liệu nội bộ không hợp lệ trả FastAPI 422. Nếu các dòng hợp lệ đều bị loại trước khi gửi, xử lý ngay theo mục 5.3.
- Trần mái và số thiết bị đã nằm trong `limit`. Chỉ có một mã dùng mái trong D1. Không đưa thêm biến giả sử mỗi thiết bị có thể chia nhỏ.

### 5.2. Thuật toán chính xác và thứ tự ưu tiên

Chọn [Google OR-Tools CP-SAT](https://developers.google.com/optimization/cp/cp_solver) cho bài toán tuyến tính nguyên của D3. Mỗi phương án chỉ chọn theo bước nguyên nên không cần biến liên tục. Đây là một trong hai cách đã nêu trong [tài liệu kỹ thuật](kien-thuc-can-tim-hieu.md#L72). Cố định [gói 9.14.6206](https://pypi.org/project/ortools/9.14.6206/) để kiểm thử nhất quán trên Python 3.11 của CI và môi trường Windows. Không dùng số thực để so sánh tính khả thi.

```text
Với mỗi mã i theo thứ tự tăng dần, tạo biến nguyên x[i] từ 0 đến limit[i].
C = tổng cost_milli_vnd[i] × x[i]
R = tổng reduction_micro_kg[i] × x[i]

Khi có ngân sách, thêm C <= budget_milli_vnd.
Với mỗi pool có trần, thêm tổng reduction của pool <= trần tương ứng.
MIN_COST còn yêu cầu R >= target_micro_kg.

MAX_REDUCTION   lượt 1 tối đa R      lượt 2 tối thiểu C
MIN_COST        lượt 1 tối thiểu C   lượt 2 tối đa R
Sau hai lượt, lần lượt tối thiểu x[i] theo thứ tự mã để phá hòa.
```

Sau mỗi lượt `OPTIMAL`, lấy giá trị **nguyên** qua `solver.value(expr)`, cố định đẳng thức cho mục tiêu vừa giải rồi thay mục tiêu. Không lấy số float từ `objective_value`. Không dùng tổng điểm với trọng số rất lớn. Ví dụ hai giải pháp có cùng chi phí và cùng mức giảm, quyết định theo vector số bước nhỏ nhất theo thứ tự mã. Đổi thứ tự đầu vào không đổi kết quả.

Dùng `cp_model.CpModel`, `CpSolver`, `num_search_workers=1`, `random_seed=42`. Mỗi request có một hạn chung 1,5 giây tính từ `time.monotonic()` trước khi dựng mô hình. Mỗi lượt đặt `max_time_in_seconds` bằng phần còn lại. Không dùng chung đối tượng solver giữa các request. Bỏ lượt khi không còn thời gian. Sau mỗi nghiệm hợp lệ lưu bản sao số bước để dùng nếu lượt sau hết giờ.

### 5.3. Phản hồi nội bộ và trạng thái

Nội dung `solve-response.json` phải là kết quả sau khi đã xét cả trường hợp hòa.

```json
{
  "status": "OPTIMAL",
  "selection": [
    {"code": "LED_LIGHTING", "lots": 100},
    {"code": "SOLAR_ROOFTOP", "lots": 2},
    {"code": "VFD_MOTOR", "lots": 3}
  ]
}
```

| Trạng thái | Quy tắc trả về |
|---|---|
| `OPTIMAL` | Đã xong mọi lượt. Chỉ trả các dòng `lots > 0` theo mã tăng dần. Nghiệm rỗng với ngân sách thấp vẫn là kết quả hợp lệ. |
| `FEASIBLE` | Đã có phương án khả thi nhưng một lượt chỉ tìm được `FEASIBLE` hoặc hết giờ ở lượt sau. Dừng và trả nghiệm hợp lệ gần nhất. UI ghi “Phương án khả thi, chưa chứng minh tối ưu”. |
| `INFEASIBLE` | Chỉ khi lượt đầu của `MIN_COST` chứng minh không có nghiệm. `selection=[]`. Không dùng trạng thái này cho timeout. |
| Không có dòng đủ điều kiện | Nếu D1 không rỗng và có mã hỗ trợ nhưng tất cả bị loại, Java tự trả `OPTIMAL` rỗng ở `MAX_REDUCTION` hoặc `INFEASIBLE` ở `MIN_COST`. Nếu D1 chỉ có mã không hỗ trợ, trả `422 NO_SUPPORTED_OPTIONS`. |
| Hết giờ chưa có nghiệm | FastAPI trả `504` cùng `detail.code=PLANNER_TIMEOUT`. Không dựng phương án 0 giả. |
| `MODEL_INVALID` hoặc vô nghiệm trái logic | FastAPI trả `500` cùng `detail.code=PLANNER_MODEL_ERROR`. Bao gồm trường hợp `MAX_REDUCTION` vô nghiệm dù luôn có phương án 0 hoặc lượt sau vô nghiệm khi đã có nghiệm trước. |

**Kiểm tra lần hai tại Java.** Chỉ chấp nhận các trạng thái và cặp mã, số bước đúng hợp đồng. Kiểm tra ID mã duy nhất, thứ tự, số bước nguyên dương trong trần, đúng các phương án đã gửi, không có phần tử thừa. Tính lại vốn, diện tích, giảm theo nguồn, mục tiêu tối thiểu, đúng trần vốn bằng dữ liệu đầu vào. Không nhận tổng từ Python. `INFEASIBLE` đi cùng lựa chọn hoặc xuất hiện ở `MAX_REDUCTION` là lỗi. Phản hồi sai trả `502 INVALID_PLANNER_RESPONSE`, không chọn một phần kết quả.

## 6. Phản hồi công khai, phép tính và lỗi

### 6.1. Phản hồi thành công

Dùng `record` Java và `interface` TypeScript cùng tên trường camelCase. JSON dưới đây là ví dụ một dòng ở mốc **300.000 đồng** của mục 9, riêng ví dụ này giả sử D2 chưa lưu mục tiêu. Tên và chuỗi nguồn rút ngắn trong minh họa, khi chạy trả nguyên văn từ D1. Các ID phải lấy từ yêu cầu đã kiểm tra.

```json
{
  "periodId": "22222222-2222-4222-8222-222222222222",
  "facilityId": "11111111-1111-4111-8111-111111111111",
  "mode": "MAX_REDUCTION",
  "basis": "INVENTORY",
  "status": "OPTIMAL",
  "budgetVnd": 300000,
  "roofAreaM2": 60,
  "baselineKg": 247480,
  "assumption": true,
  "warnings": [{"code": "ASSUMED_DATA"}],
  "items": [
    {
      "code": "LED_LIGHTING",
      "nameVi": "Thay đèn huỳnh quang bằng đèn LED",
      "nameEn": "Replace fluorescent lighting with LED",
      "lots": 1,
      "units": 1,
      "unit": "bộ đèn",
      "investmentVnd": 300000,
      "annualSavingVnd": 197964,
      "annualReductionKg": 66.8196,
      "roofUsedM2": 0,
      "assumption": true,
      "assumptions": "Một bộ hai bóng, 108 kWh/năm",
      "source": "GIẢ ĐỊNH – V15"
    }
  ],
  "totals": {
    "investmentVnd": 300000,
    "unspentVnd": 0,
    "annualSavingVnd": 197964,
    "annualReductionKg": 66.8196,
    "roofUsedM2": 0,
    "simplePaybackYears": 1.52,
    "remainingKg": 247413.1804,
    "reductionPct": 0.027
  }
}
```

- `status`, `basis`, `mode`, hai ID, `assumption`, `warnings` và `items` luôn hiện diện. `items` sắp theo mã, `lots` là số bước, `units` là số đơn vị tính giá. Ví dụ 3 động cơ 10 kW trả `lots=3` và `units=30`. `roofUsedM2` chỉ dương với mặt trời. `assumption=true` ở cấp kế hoạch khi có dòng được chọn còn là giả định. Luôn giữ cảnh báo về phạm vi mô phỏng độc lập với cờ này.
- Spring có `default-property-inclusion: non_null`. Trường tùy chọn không có giá trị thì bỏ khóa JSON. TypeScript dùng `?` và xử lý cả `null`, không dùng `||` để thay giá trị 0. Các số công khai là JSON number, tiền tính bằng VND, giảm theo kg/năm, diện tích theo m². Dùng `BigDecimal` đến bước cuối. Trước khi trả, nếu phần nguyên của số công khai vượt `9_007_199_254_740_991` trả `422 PLANNER_RANGE`.
- `totals` là tổng các dòng chưa làm tròn. `unspentVnd = budgetVnd − investmentVnd` khi có trần. `simplePaybackYears = investmentVnd / annualSavingVnd`, lấy 2 số lẻ `HALF_UP` khi tiết kiệm > 0 và có phương án. Tiết kiệm ≤ 0 thì bỏ trường này. Chi phí 0 với tiết kiệm dương cho kết quả 0 năm.
- Có cơ sở thì `remainingKg = baselineKg − annualReductionKg`, `reductionPct = annualReductionKg × 100 / baselineKg` với 4 số lẻ `HALF_UP`. Chế độ `PROJECT_MONTHS` thêm `projectedFromMonths`. Không trừ tiền tiết kiệm trong năm vào vốn đầu tư ban đầu.
- Khi có mục tiêu áp dụng, thêm `targetReductionPct`, `targetKg` và `targetMet` so với giá trị chính xác trước khi làm tròn. Thêm `targetYear` nếu dùng mục tiêu D2. `MIN_COST` có tỷ lệ do caller gửi thì không gắn năm từ D2. `MAX_REDUCTION` thiếu mục tiêu D2 vẫn chạy.
- `OPTIMAL` rỗng có `items=[]`, tổng vốn, giảm, tiết kiệm, mái dùng bằng 0, tiền dư bằng cả ngân sách. `INFEASIBLE` trả HTTP 200, `items=[]`, có mục tiêu, `targetMet=false` và **bỏ cả `totals`**. Không hiển thị 0 đồng như một kế hoạch đạt mục tiêu.
- `warnings` là mảng `{code, optionCode?}` loại trùng, sắp theo `code` rồi `optionCode`. Các mã cố định gồm `ASSUMED_DATA`, `EQUIPMENT_ONLY`, `PROJECTED_BASELINE`, `ABOVE_SAVED_BUDGET`, `ROOF_CAPPED`, `ROOF_UNKNOWN`, `NO_SELECTION`, `OPTIMUM_UNPROVEN`. Gắn lần lượt khi có dữ liệu giả định, chỉ xét thiết bị, có quy năm, vượt ngân sách D2, mái bị D2 giới hạn, thiếu mái khi có mã mặt trời, có nghiệm rỗng và có nghiệm chỉ khả thi. Hai mã bắt buộc kèm `optionCode` là `UNSUPPORTED_OPTION` và `ZERO_REDUCTION`. UI dịch thông điệp, không hiển thị mã lỗi thô.

### 6.2. Lỗi HTTP qua Spring

Dùng [ApiException](../backend/src/main/java/com/ecotrace/common/exception/ApiException.java) và handler hiện có, cấu trúc `{code,message,details?}`. Không trả stack trace hay nội dung lỗi Python cho trình duyệt.

| HTTP và mã | Hành vi UI |
|---|---|
| 400 `VALIDATION_ERROR` | Hiện lỗi dưới trường, không gửi lại trước khi sửa. `details` dùng danh sách `{field,message}`. |
| 401, 403, 404 | Giữ xử lý phiên sẵn có. Xóa phương án, yêu cầu đăng nhập, kiểm tra quyền hoặc chọn lại kỳ đúng trường hợp. |
| 422 `BASELINE_UNAVAILABLE`, `INVALID_PERIOD_BASIS` | Hướng dẫn chọn kỳ đủ dữ liệu, tính phát thải hoặc chủ động chuyển sang chỉ xét thiết bị. Không tự tính lại kỳ. |
| 422 `TARGET_REQUIRED`, `TARGET_REQUIRES_BASELINE` | Thiếu mục tiêu hoặc gửi `MIN_COST` với `EQUIPMENT_ONLY`. Kiểm tra cả qua API. |
| 422 `EMPTY_CATALOG`, `NO_SUPPORTED_OPTIONS`, `INVALID_CATALOG`, `PLANNER_RANGE` | Hiện thông báo kiểm tra danh mục, đơn vị hoặc giới hạn dữ liệu. Không đưa fixture thay vào. |
| 502 `INVALID_PLANNER_RESPONSE`, `PLANNER_UPSTREAM_ERROR` | Phản hồi lỗi định dạng hoặc FastAPI trả lỗi khác 504, kể cả lỗi hợp đồng 422 nội bộ. Cho phép thử lại. |
| 503 `PLANNER_UNAVAILABLE` | Dịch vụ tắt hoặc không kết nối được. Cung cấp nút “Thử lại”. |
| 504 `PLANNER_TIMEOUT` | Quá thời gian kết nối, đọc hoặc Python báo hết giờ. Nút “Thử lại” giữ nguyên đầu vào. |

## 7. Màn hình Tối ưu

### 7.1. Bố cục và tương tác

Đặt `BudgetSimulator` ngay sau hàng tiêu đề trang `/optimizer`, trước phần gợi ý AI hiện có. Không phụ thuộc `aiBatch` hoặc danh sách khuyến nghị cũ. Không tạo trang, menu hoặc popup mới. Nếu chưa chọn xưởng hay kỳ thì hiển thị hướng dẫn ở vị trí khối mô phỏng. Nếu đang tải thì hiển thị khung chờ. Chỉ dựng form khi `period.facilityId === facility.id` và hai đối tượng đúng ID trong [useCurrentContext](../frontend/src/hooks/useCurrentContext.ts).

```text
Mô phỏng ngân sách                             Chỉ xem thử · Không lưu
Xưởng sợi  ·  Kỳ 2026                         [Theo kiểm kê năm       ▾]

Ngân sách thử (triệu đồng)   [ 100 ]           [Đặt lại]
0 ├──────────────────────●────────────────────────┤ 200 triệu
Mức đã lưu 80 triệu đồng · Đang thử cao hơn 20 triệu đồng

Thiết bị có thể nâng cấp
Mái (m²) [60]    Bộ đèn [100]    Số động cơ [3]    kW/chiếc [10]
Lò hơi dầu có thể chuyển đổi (tấn hơi/giờ) [0]

Kết quả cho 100 triệu đồng                      Dùng số liệu giả định
Hoàn vốn 1,46 năm     Vốn đầu tư 100 triệu      Còn dư 0 đồng
Tiết kiệm 68.554.200 đồng/năm                    Giảm 23,14 tấn CO₂e/năm
Phát thải 247,48 → 224,34 tấn CO₂e/năm         Giảm 9,35%

Giải pháp             Số lượng           Vốn           Giảm mỗi năm
Thay đèn LED          100 bộ             30 triệu      6,68 tấn
Điện mặt trời         2 kWp              19 triệu      1,61 tấn
Biến tần              3 × 10 kW          51 triệu      14,85 tấn
[Chi tiết nguồn và giả định]
```

Bố cục trên minh họa D2 lưu 80 triệu. Ca kiểm thử mục 9 dùng D2 lưu 100 triệu. Giữ phong cách hiện tại bằng Tailwind, `Button`, `Input` và kiểu số của [lib/format.ts](../frontend/src/lib/format.ts). Màn hình từ 1024 px dùng hai cột điều khiển và kết quả. Dưới 1024 px hiển thị lần lượt. Dưới 640 px thay bảng bằng danh sách thẻ, không tràn ngang ở 375 px. Giữ nhãn bên ngoài input. Dùng `<details>` cho nguồn, giả định, diện tích đã dùng, vốn và mức tiết kiệm từng dòng. Không thêm thư viện giao diện.

1. Lấy `optimizerApi.getConstraints(facilityId, signal)` bằng TanStack Query, khóa `keys.optimizerConstraints(sessionVersion, userId, facilityId)`. Trường D2 có thể vắng vì Spring bỏ null. Dữ liệu trống là hợp lệ. Nếu lỗi tải, hiện “Không tải được cấu hình nhà máy” và “Thử lại”. Không khởi tạo form bằng dữ liệu giả. Làm mới lúc mở khối, tắt tự tải khi focus, không ghi đè chỉnh sửa sau khi người dùng bắt đầu nhập.
2. Khi bắt đầu, ngân sách bằng D2 nếu có, kể cả 0. Nếu không có, ô để trống, thanh kéo ở đầu và ghi “Chọn ngân sách để bắt đầu”. Không tự gửi 0. Nếu D2 là số lẻ đồng hay ngoài giới hạn, hiện lỗi và yêu cầu nhập mới. Diện tích lấy từ D2, trống nếu chưa khai. Thiết bị ban đầu bằng 0, kèm nhắc “Chỉ nhập thiết bị có thể nâng cấp”. Tắt ô kW và đặt 0 khi số động cơ bằng 0. Nút “Đặt lại” khôi phục trạng thái ban đầu của xưởng và kỳ, không gọi PUT.
3. Kỳ đủ 12 tháng tròn mặc định “Theo kiểm kê năm”. Kỳ khác mặc định “Chỉ xét thiết bị” với cảnh báo luôn hiển thị. Chỉ mở lựa chọn “Quy đổi từ kỳ đang chọn” khi đủ 1–11 tháng tròn. Tính theo phần ngày ISO, tránh đổi múi giờ. Cho người dùng chủ động chọn lại, không tự chuyển sau khi đã gửi.
4. Không gửi POST khi ngân sách trống, số nhập lỗi, thiếu xưởng/kỳ/quyền hoặc không có thiết bị và mái khả dụng. Khi tất cả đều bằng 0, ghi “Nhập ít nhất một loại thiết bị hoặc diện tích mái để tính”. Phân biệt trường hợp này với ngân sách 0 có thiết bị, vẫn phải gửi yêu cầu. Đổi mái về 0 là chủ động bỏ điện mặt trời. Xóa ô mái là dùng D2 nếu có, hiện giá trị D2 áp dụng bên cạnh.
5. Dữ liệu D1 có thể thay đổi. Hiện huy hiệu “Dùng số liệu giả định” và chữ “Giả định” cho từng dòng `assumption=true`. Khi có cơ sở, hiện “Trước → Sau” cùng đơn vị tấn/năm và tỷ lệ. Nếu D2 có mục tiêu, nêu “Đạt” hoặc “Chưa đạt” theo `targetMet`, không tự làm tròn để so. Trường hợp `EQUIPMENT_ONLY` bỏ các so sánh này.
6. Định dạng theo VI/EN bằng `useTranslation` và `Intl.NumberFormat`. Thêm nhánh `optimizer.budgetSimulator` trong cả hai JSON, giữ nguyên khóa cũ. Dịch nhãn, trạng thái, cảnh báo và lỗi. Tên chọn từ `nameVi` hoặc `nameEn`. Chuỗi trích từ nguồn D1 giữ nguyên, render như văn bản. Tiền hiển thị đến đồng, có thể viết triệu nếu chia hết 1 triệu. Tấn = kg / 1.000, hiển thị 2 số lẻ, khi dương dưới 0,01 tấn thì hiển thị kg với tối đa 6 số lẻ. Tỷ lệ, hoàn vốn hiển thị 2 số lẻ. Giá trị dương bị làm tròn về 0 hiển thị “< 0,01” kèm đơn vị tương ứng. `reductionPct` đã là phần trăm, không nhân 100 lần hai.
7. Nếu không có hoàn vốn do không tiết kiệm, hiển thị “Chưa có thời gian hoàn vốn theo số liệu này”. Nếu nghiệm rỗng, hiện “Chưa chọn được giải pháp trong các giới hạn hiện tại”, không kết luận riêng do ngân sách. Không render bảng trống. Giữ gợi ý cũ hoạt động kể cả khi D3 bị lỗi.

### 7.2. Thanh kéo và ô số

- Chỉ có một nguồn giá trị ngân sách hợp lệ là số nguyên `budgetVnd` trong bộ nhớ React. Ô văn bản nhập **triệu đồng**, chấp nhận `100`, `100,5`, `100.5`, tối đa 6 số lẻ. Bỏ khoảng trắng hai đầu. Chỉ nhận chữ số và tối đa một dấu phẩy hoặc chấm làm dấu thập phân. Không cho nhập phân nhóm, số mũ, số âm hoặc hai dấu. Có dòng giúp “Nhập theo triệu đồng, ví dụ 1,25 = 1.250.000 đồng. Không dùng dấu phân nhóm”. Hiện số đồng đã chuyển ngay bên dưới.
- Trong `budgetInput.ts` tách phần nguyên, đệm phải phần lẻ thành 6 chữ số rồi ghép thành số đồng. So giới hạn trước khi chuyển `Number`, không dùng phép nhân float hoặc `parseFloat` để làm tròn tiền. Chuỗi trống, dấu thập phân còn dang dở và chuỗi sai đều hủy kết quả cũ. Khi rời ô, chuẩn hóa số hợp lệ, bỏ số 0 thừa ở cuối phần lẻ. Áp dụng cùng nguyên tắc không phân nhóm cho ô thiết bị theo số lẻ ở mục 4.1. Không sửa hàm parse dùng chung của P4.
- Dùng `input type="range"` điều khiển bằng React. Dải đầu từ 0 đến 200.000.000 đồng để demo. Đầu trên là mốc nhỏ nhất đủ bao phủ ngân sách trong dãy **200 triệu, 500 triệu, 1 tỷ, 2 tỷ, 5 tỷ, 10 tỷ, 20 tỷ, 50 tỷ, 100 tỷ, 200 tỷ, 500 tỷ, 1.000 tỷ, 2.000 tỷ, 5.000 tỷ, 10.000 tỷ**. Nút “Mở rộng thang” tăng một mốc, tắt ở mốc cuối. Khi nhập số cao hơn, tự mở đến mốc phù hợp. Không tự co khi kéo xuống. “Đặt lại” khởi tạo lại thang theo D2.
- Dùng `min=0`, `max=trần hiện tại`, `step=1` theo đồng để giữ đúng mọi số nhập tay. Với thao tác kéo, làm tròn đến bội gần nhất của `max / 2000` đồng, chặn trong [0, max]. Ở thang 200 triệu, mỗi bước là 100.000 đồng. `ArrowRight/Up` tăng một bước, `ArrowLeft/Down` giảm một bước, `Home/End` tới 0/trần. Xử lý phím trên range bằng `preventDefault` để không phát sinh thêm thay đổi. Ô nhập tay không bị ép vào bước kéo. Kéo cập nhật chữ và số tiền ngay, không đợi API.
- Có `label` liên kết với range và ô nhập riêng, `aria-valuetext` đọc được số tiền theo ngôn ngữ đang chọn, vùng kết quả `aria-busy` và một vùng `aria-live="polite"` chỉ đọc kết quả sau khi hoàn thành. Có thể dùng bằng bàn phím và cảm ứng. Lỗi nhập liên kết qua `aria-describedby`, `aria-invalid`. Cho phép kéo ngay cả khi đang tính.

## 8. Tránh hiển thị nhầm kết quả khi kéo nhanh

Dùng hook `useBudgetPlan` với `useEffect`, `useRef`, `setTimeout` và `AbortController`. Dùng TanStack Query cho GET cấu hình. POST mô phỏng chạy trực tiếp qua `optimizerApi.plan(periodId, request, signal)`, không cấu hình tự retry hoặc lưu vào localStorage. Không gọi Python từ giao diện.

```text
Khi đổi một trường, kể cả xóa thành rỗng
  tăng số thứ tự, hủy timer và abort yêu cầu trước ngay
  tạo khóa từ sessionVersion, userId, facilityId, periodId và body đã chuẩn hóa
  ẩn kết quả không khớp khóa, xóa lỗi cũ
  nếu đầu vào chưa hợp lệ thì dừng
  nếu hợp lệ thì hiện trạng thái chờ và đặt timer 300 ms

Khi timer chạy
  tạo AbortController riêng và hạn chờ phía UI 6 giây
  gửi đúng một POST cho ảnh chụp đầu vào bất biến
  chỉ nhận kết quả khi số thứ tự, khóa và phiên đăng nhập vẫn khớp
  kiểm tra cả periodId, facilityId, mode, basis và budgetVnd trả về
  nếu không khớp thì báo lỗi phản hồi, không hiển thị dữ liệu
  chỉ yêu cầu mới nhất được phép thay đổi trạng thái loading hoặc lỗi

Khi đổi kỳ, đổi xưởng, đổi phiên, rời trang
  hủy cả timer chờ, timer timeout và request, bỏ toàn bộ kết quả và đầu vào cũ
```

- Đặt `key` trên component con chứa form theo `sessionVersion:userId:facilityId:periodId`. Đọc phiên từ `useAuthStore`. Kiểm tra khóa ngay lúc render để tránh lóe kết quả kỳ cũ trước khi effect dọn xong. Khóa body phải có mọi trường, gồm cả thiết bị, mục tiêu, cơ sở và mái. Hai lần chọn 100 triệu ở chuỗi 100 → 50 → 100 có số thứ tự khác nhau.
- Bỏ qua cả thành công và lỗi của request đã hủy, kể cả `ApiError(0, "NETWORK_ERROR")` do [client](../frontend/src/api/client.ts) bọc lỗi fetch. Phân biệt timeout hiện tại bằng cờ riêng. Không để `finally` của lần cũ xóa trạng thái lần mới. Dùng nút “Thử lại” gửi ngay một yêu cầu cùng đầu vào hợp lệ, hủy timer đang có. Không gửi trùng do React StrictMode, blur, nhả chuột hay đổi ngôn ngữ.
- Khi chờ, hiển thị “Đang tính cho {ngân sách}…” và khung chờ thay cho mọi chỉ số cũ. Không dự đoán kết quả. Không khóa thanh kéo. Một thay đổi **giá trị hợp lệ thực sự** mới bắt đầu lượt tính, đổi `100` thành `100,0` không cần gọi lại. Khi cùng dữ liệu đã bị hủy do nhập sai rồi sửa lại, phải tính mới.

## 9. Bộ đáp án độc lập để nghiệm thu

### 9.1. Kịch bản xưởng sợi

Mẫu chuẩn dùng D1 giả định sau V15, diện tích 60 m², 100 bộ đèn, 3 động cơ giống nhau 10 kW, không có lò hơi dầu. D2 lưu ngân sách 100.000.000 đồng, mục tiêu 10% năm 2030. Kỳ từ 01/01 đến 31/12/2026 có 400.000 kWh điện lưới, hệ số mẫu 0,6187 kg/kWh, không có nguồn khác. Mức cơ sở bằng **247.480 kg CO₂e/năm**. Mẫu này thay con số tròn 200 tấn trong ví dụ thảo luận để có thể tạo lại bằng API với số kWh nguyên.

| Mỗi bước | Giá (đồng) | Tiết kiệm (đồng/năm) | Giảm (kg/năm) | Số bước cho phép |
|---|---:|---:|---:|---:|
| Một bộ LED | 300.000 | 197.964 | 66,8196 | 0–100 |
| Một động cơ 10 kW | 17.000.000 | 14.664.000 | 4.949,6 | 0–3 |
| Mặt trời 1 kWp | 9.500.000 | 2.382.900 | 804,31 | 0–10 |

Với `L` bộ đèn, `M` động cơ và `S` kWp, tính độc lập bằng `kWh = 108L + 8000M + 1300S`. Mức giảm kg bằng `kWh × 6187 / 10000`, tiết kiệm bằng `kWh × 1833`. Dùng vòng lặp duyệt **101 × 4 × 11 = 4.444 tổ hợp** cho bộ mẫu này trong test, loại tổ hợp vượt trần. Không gọi helper nào của planner trong hàm tính đáp án.

### 9.2. Bảng kỳ vọng khi kéo

Trong `budgets.json` dùng mảng object khóa `budgetVnd, led, motors, solarKwp, investmentVnd, reductionMicroKg, savingVnd`. Ghi tiền theo đồng, lượng giảm nhân 1.000.000 thành số nguyên, bỏ dấu phân nhóm. Các hàng dưới đây đã đối chiếu bằng duyệt tổ hợp, chưa phải kết quả chạy API.

| Ngân sách (đồng) | LED | Động cơ | kWp | Vốn thực chi (đồng) | Giảm (kg/năm) | Tiết kiệm (đồng/năm) |
|---:|---:|---:|---:|---:|---:|---:|
| 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| 299.999 | 0 | 0 | 0 | 0 | 0 | 0 |
| 300.000 | 1 | 0 | 0 | 300.000 | 66,8196 | 197.964 |
| 10.000.000 | 33 | 0 | 0 | 9.900.000 | 2.205,0468 | 6.532.812 |
| 17.000.000 | 0 | 1 | 0 | 17.000.000 | 4.949,6 | 14.664.000 |
| 50.000.000 | 53 | 2 | 0 | 49.900.000 | 13.440,6388 | 39.820.092 |
| 80.000.000 | 96 | 3 | 0 | 79.800.000 | 21.263,4816 | 62.996.544 |
| 81.000.000 | 100 | 3 | 0 | 81.000.000 | 21.530,76 | 63.788.400 |
| 90.000.000 | 98 | 3 | 1 | 89.900.000 | 22.201,4308 | 65.775.372 |
| 99.999.999 | 99 | 3 | 2 | 99.700.000 | 23.072,5604 | 68.356.236 |
| 100.000.000 | 100 | 3 | 2 | 100.000.000 | 23.139,38 | 68.554.200 |
| 120.000.000 | 100 | 3 | 4 | 119.000.000 | 24.748 | 73.320.000 |
| 176.000.000 | 100 | 3 | 10 | 176.000.000 | 29.573,86 | 87.617.400 |
| 200.000.000 | 100 | 3 | 10 | 176.000.000 | 29.573,86 | 87.617.400 |

**Kiểm tra quan trọng.** Tăng từ 81 lên 90 triệu làm số bộ LED giảm từ 100 xuống 98 để đủ tiền lắp điện mặt trời. Đây là hành vi đúng. Chỉ yêu cầu tổng mức giảm tối ưu không đi xuống khi tăng ngân sách và giữ nguyên đầu vào khác. Không yêu cầu từng dòng phải tăng.

- 100 triệu dùng 12 m² mái, hoàn vốn 1,46 năm, giảm 9,35%, còn 224.340,62 kg/năm, chưa đạt mục tiêu 10%. Đặt mái 0 thì phương án tốt nhất dùng 81 triệu, còn dư 19 triệu.
- 120 triệu đạt 10%, dư 1 triệu. 200 triệu dùng hết 60 m² mái, dư 24 triệu. Quay về 50 triệu phải trả đúng hàng cũ.
- `MIN_COST` với 10% không áp trần vốn cần 119 triệu. Với 100 triệu thì vô nghiệm. Mục tiêu 12% tương đương 29.697,6 kg/năm, vượt khả năng của thiết bị dù bỏ trần ngân sách.
- Ca bổ sung dùng **mức cơ sở khác** 200.000 kg từ nguồn điện, mục tiêu 12%. Cần ít nhất 24.000 kg. Đáp án là 89 bộ LED, 3 động cơ, 4 kWp, chi 115.700.000 đồng, giảm 24.012,9844 kg. Tách fixture khỏi ca 247.480 kg.

## 10. Ma trận kiểm thử bắt buộc

### 10.1. Python

- `test_planner.py` gọi OR-Tools thật cho cả 14 mốc, hai chế độ và giới hạn nguồn. Dùng `itertools.product` cùng so sánh số nguyên. Tạo thêm 100 bài toán nhỏ bằng `random.Random(42)`, 1–4 mã, mỗi trần 1–4, giá 0–100, giảm 1–100, ngân sách 0–400, trần mỗi nguồn 0–800, mục tiêu 1–800 (đều theo đơn vị nội bộ). Đối chiếu cả hai mục tiêu, trạng thái, số bước và thứ tự phá hòa bằng duyệt hết. So tối đa theo khóa `(-R, C, tuple(x))` và tối thiểu theo `(C, -R, tuple(x))` bằng phép lấy khóa nhỏ nhất.
- Phủ trường hợp toàn chi phí 0, cùng điểm, chỉ còn một nghiệm, chỉ có nghiệm rỗng, trần điện chặt, dầu bằng 0, đảo thứ tự danh mục, mục tiêu bằng đúng mức tối đa và cao hơn 1 phần triệu kg. Chỉ giả lập solver cho nhánh khó ép như timeout, `MODEL_INVALID`, `FEASIBLE` và lượt phá hòa hết giờ.
- `test_planner_api.py` dùng FastAPI TestClient, nạp cặp JSON mục 5, xác nhận mã và thứ tự. Test lỗi trường thừa, mode sai, mã lạ, trùng mã, nhầm pool, số dạng chuỗi, giới hạn tràn, giá âm, thiếu trần và mảng rỗng. Chặn lời gọi Gemini bằng stub ném lỗi nếu bị gọi. Chạy ca thành công với `mock_mode` cả hai giá trị và khóa trống, kết quả phải giống nhau. Chạy cả [test_contract.py](../ai-service/tests/test_contract.py) để bảo vệ API cũ.

### 10.2. Spring Boot

Đặt dưới `backend/src/test/java/com/ecotrace/optimizer/plan/`. Test thuần chạy không cần Docker. Dùng [OptimizerConstraintIT](../backend/src/test/java/com/ecotrace/optimizer/OptimizerConstraintIT.java) làm mẫu cho PostgreSQL và cách tạo hai tenant. Dùng fixture ở `../ai-service/tests/fixtures/d3/` từ thư mục backend, dùng đường dẫn tương đối với `project.basedir` của Maven hoặc `user.dir` nếu chạy từ backend. Không hardcode ổ đĩa.

| File | Ca phải có |
|---|---|
| `PlannerInputsTest.java` | V15 × số đơn vị, `maxUnits` trống, bằng 0, lẻ, thiếu mái, mái đã lưu thấp hơn, lò trọn bộ 0,5 t/h, động cơ 5,5 kW, dữ liệu D1 thiếu/sai đơn vị, tràn, giá 0, mục tiêu làm tròn lên. Cùng điện lưới phải chung trần. Không lấy hơi mua, xăng hoặc diesel di động làm nguồn cho lò. |
| `PlannerServiceTest.java` | Tổng từ từng dòng, số dư vốn, hoàn vốn khi tiết kiệm âm/0, mốc 300.000 và 100 triệu, rỗng, vô nghiệm, cờ giả định, cảnh báo đúng, trần 0 khác null. Từ chối mã giả, dòng trùng, số bước vượt trần, chọn quá vốn, quá phát thải và thiếu mục tiêu. |
| `PlannerClientTest.java` | Stub HTTP cục bộ với `com.sun.net.httpserver.HttpServer` trên cổng ngẫu nhiên. So cây JSON request với fixture, trả response fixture, kiểm tra đường dẫn, lỗi JSON, lỗi HTTP, timeout, tắt dịch vụ, không retry. Không gọi Gemini. |
| `PlannerControllerTest.java` | Dùng `@WebMvcTest(PlannerController.class)`, nhập `SecurityConfig` và `JwtAuthFilter` của ứng dụng vào test context nếu chưa có. Dùng `@MockitoBean` cho `PlannerService` và `JwtService`. Cho `parseAccessToken` trả `AuthPrincipal` ứng với từng vai trò thử. Kiểm tra deserialize nghiêm, field lạ, UUID sai, sai kiểu và quyền qua filter thật. Không JWT nhận 401, VIEWER và SYSTEM_ADMIN nhận 403, EDITOR và OWNER với body hợp lệ nhận 200. Không tắt method security. |
| `PlannerIT.java` | Kế thừa `PostgresIntegrationTestSupport`, dùng dữ liệu seed Flyway và mock riêng `PlannerClient`. Hai tổ chức, kỳ khác xưởng, kỳ khóa, kỳ chưa tính, một hoạt động thiếu record, kỳ năm đủ, tháng 2 nhuận, kỳ quý, biên giữa hai năm. Kỳ 1 tháng 1.000 kg cho 12.000 kg khi chủ động quy năm. Sai tổ chức/xưởng không chạm client. Đọc lại D2 và summary trước/sau nhiều POST phải bằng nhau. |

Trong `PlannerIT`, [TestTenant.registerAndLogin](../backend/src/test/java/com/ecotrace/support/TestTenant.java) đặt principal vào `SecurityContext` cho lời gọi trực tiếp tới service. Gọi `TestTenant.logout()` trong `@AfterEach`. Token HTTP thật đến từ `/auth/register` trong mục 11. Không đưa phụ thuộc Docker vào các lớp `*Test`.

### 10.3. React và trình duyệt

Trong `frontend/src/test/` dùng Vitest, Testing Library và `QueryClient` riêng cho từng ca. Tái dùng mẫu [industry-profile-races.test.tsx](../frontend/src/test/industry-profile-races.test.tsx). Không gọi mạng thật trong Vitest.

- `budget-input.test.ts` kiểm `0`, `0,000001`, `0.299999`, `99,999999`, `100`, `100,5`, `100.5`, `1.000.000`, chuỗi rỗng, `1e3`, `-1`, 7 số lẻ và giới hạn tối đa. Kiểm tra thang tự mở, giữ thang khi kéo xuống, đặt lại, bước kéo và phím mũi tên.
- `budget-simulator.test.tsx` kiểm VI/EN, quyền, thiếu xưởng/kỳ, tải cấu hình D2 thất bại, ngân sách D2=0, không có ngân sách, đổi nguồn cơ sở, lỗi nhập, kết quả rỗng, thiếu hoàn vốn, cảnh báo giả định, không hiển thị tỷ lệ khi chỉ xét thiết bị, tab nguồn, nút thử lại. Kiểm form cũ và `ScenarioSimulator` vẫn vào được.
- `budget-races.test.tsx` dùng timer giả và promise điều khiển được. Gửi 20 sự kiện cách nhau 20 ms. Tại 299 ms sau sự kiện cuối chưa có POST, sau 1 ms có đúng một POST cho giá trị cuối. Đã có POST A rồi chuyển sang B, cho B thành công trước và A thành công hoặc thất bại sau. Màn hình chỉ chứa B. Lặp với A → B → A, đổi thiết bị cùng ngân sách, đổi user, xưởng, kỳ, logout, giá trị không hợp lệ, unmount, lỗi 503 và timeout. Việc đổi ngôn ngữ chỉ định dạng lại. Kiểm không phát PUT.
- Tạo `frontend/e2e/optimizer-budget.spec.ts`. Một nhóm chạy bằng mock API có kiểm soát thứ tự. Một nhóm chạy cả hệ thống theo mục 11 khi `D3_LIVE=1`. Giữ test mock luôn chạy. Với cấu hình [Playwright](../frontend/playwright.config.ts) hiện tại, dùng hai kích thước trong chính spec Chromium qua `page.setViewportSize`, 1366×768 và 375×812. Đặt viewport trước khi vào trang. Kiểm `scrollWidth <= clientWidth`, kéo thực bằng chuột, dùng bàn phím, nhập tay, đổi ngôn ngữ. Chụp ảnh kết quả bằng `test.info().outputPath(...)`, không commit thư mục output.

## 11. Tạo dữ liệu chạy xuyên suốt và demo

Chỉ chạy trên database thử riêng ở mục 12. Trong test live dùng `request` của Playwright gọi đường dẫn tương đối `/api/v1` qua Vite, không mock GET hay POST. Mỗi ca tạo tổ chức mới bằng `randomUUID()`, email riêng tại `example.com`, mật khẩu ngẫu nhiên đủ chữ số và chữ cái. Không dùng lại mật khẩu người dùng. Không log token, không lưu thông tin đăng nhập vào mã. Yêu cầu thật trên trình duyệt đi qua client của ứng dụng.

| Thứ tự | Thao tác dựng dữ liệu kiểm thử |
|---|---|
| 1 | `POST /auth/register` với `organizationName`, `fullName`, `email` và `password`. Lấy `accessToken`, `refreshToken` và `user` từ `AuthResponse`. Những bước API sau có header `Authorization: Bearer <accessToken>`. |
| 2 | `POST /facilities` với `{"name":"Xưởng sợi D3","country":"VN","gridRegion":"VN"}`. Lưu `id`. `POST /periods` với `facilityId` vừa có, `name="Năm 2026"`, `startDate="2026-01-01"`, `endDate="2026-12-31"`. |
| 3 | **Chỉ khi dựng fixture** gửi một `PUT /facilities/{facilityId}/optimizer-constraints` với `{"roofAreaM2":60,"budgetVnd":100000000,"targetReductionPct":10,"targetYear":2030}`. Chụp lại GET sau PUT. Lúc này chưa bắt đầu đo thao tác kéo. |
| 4 | `POST /activities` với `periodId` vừa có, `category="ELECTRICITY"`, `subCategory="GRID"`, `quantity=400000`, `unit="kWh"`, `activityDate="2026-12-31"`. Đây là một dòng tổng hợp cho năm thử. Đọc `GET /periods/{id}/summary` và `GET /optimizer/options`. Kiểm `totalCo2eKg=247480` và dữ liệu D1 khớp mục 9. |
| 5 | Gọi hai mode trực tiếp qua Spring và so với mục 9. Gọi thêm `MIN_COST` có trần 100 triệu để xác nhận vô nghiệm. Dữ liệu seed khác thì ghi rõ khác ở cột nào, không sửa migration hoặc dữ liệu của ai để ép số. Kiểm lại trên database thử mới đúng phiên bản. |
| 6 | Tạo phiên trình duyệt bằng `page.addInitScript` theo mẫu [industry-profile.spec.ts](../frontend/e2e/industry-profile.spec.ts). `ecotrace-auth` lưu JSON `{state:{accessToken,refreshToken,user,sessionVersion:1},version:0}` và `ecotrace-context` lưu `{state:{facilityId,periodId},version:0}`. `lang` là `vi`. Chỉ khởi tạo khi chưa có phiên. Vào `/optimizer`. |
| 7 | Nhập số động cơ 3, công suất mỗi chiếc 10, bộ đèn 100, để lò hơi 0, dùng mái 60. Kiểm bảng ở 100 triệu. Di chuyển thanh tới đầu và cuối, dùng ô chính xác kiểm lần lượt các mốc mục 9. Chờ phản hồi đúng ngân sách và UI hoàn tất, không dùng sleep cố định để kết luận. |
| 8 | Đặt lại mái 0 ở 100 triệu, kiểm dư 19 triệu. Đổi lại mái 60 và thử nhập 99,999999 rồi 100. Kiểm bước nhảy đúng 1 bộ LED. Tải lại trang, đối chiếu GET D2 và summary với bản ban đầu. Đếm số POST và xác nhận 0 PUT trong lúc mô phỏng. |

**Đo độ trễ.** Trên máy chạy thực tế, thực hiện 2 lần khởi động trước khi đo, sau đó 20 lần đổi ngân sách tuần tự theo chuỗi 50 → 100 → 120 → 200 → 0 triệu, lặp 4 vòng. Chờ kết quả của từng lượt. Ghi thời gian từ input cuối đến đúng kết quả hiện ra, bao gồm 300 ms chờ, và thời gian POST riêng. Sắp 20 thời gian tăng dần, p50 là phần tử thứ 10, p95 là phần tử thứ 19. Mục tiêu cục bộ p95 từ thao tác đến kết quả ≤ 1.500 ms. Nếu chậm, ghi thời gian từng phần, kiểm tra truy vấn và số lần solver chạy. Không che độ trễ bằng số mẫu. Không biến ngưỡng hiệu năng thành test CI phụ thuộc máy.

**Demo tay một phút.** Mở Tối ưu với tài khoản thử và dữ liệu mục 9. Chuyển 50 → 100 triệu để thấy mức giảm từ 13,44 lên 23,14 tấn/năm. Tăng tới 120 triệu để thấy đạt mục tiêu 10%. Kéo 176 → 200 triệu để thấy chi phí dừng ở 176 triệu. Kết thúc bằng tải lại trang để chứng minh ngân sách lưu vẫn là 100 triệu.

## 12. Lệnh PowerShell để chạy sau khi triển khai

Dùng PowerShell tại gốc repo, không dùng CMD. Mỗi khối có thể chạy trong cửa sổ riêng. Dùng JDK 21, Node 22, Python 3.11 như CI, Docker Desktop cho PostgreSQL và Testcontainers. Nếu đã có `ai-service/.venv/Scripts/python.exe` dùng được thì giữ nguyên. Không cần khóa Gemini. Kiểm tra mã thoát sau mỗi lệnh, không coi test bị skip là đã đỗ.

### 12.1. Kiểm thử độc lập

```powershell
Set-Location C:\AI\ecoTraceGlobal
git status --short --branch
Push-Location ai-service
if (-not (Test-Path .\.venv\Scripts\python.exe)) { py -3.11 -m venv .venv }
$python = ".\.venv\Scripts\python.exe"
$env:MOCK_MODE = "true"
$env:DATABASE_URL = "sqlite:///" + (Join-Path $env:TEMP "ecotrace-d3-test.db").Replace("\", "/")
& $python -m pip install -r requirements.txt
& $python -m pip check
& $python -B -m pytest -p no:cacheprovider -q tests/test_planner.py tests/test_planner_api.py tests/test_contract.py
& $python -B -m pytest -p no:cacheprovider -q tests
Pop-Location

Push-Location backend
.\mvnw.cmd "-Dtest=Planner*Test,ScenarioSimulatorTest,SolarRuleTest" test
.\mvnw.cmd "-Dit.test=PlannerIT,OptimizerConstraintIT,AbatementOptionIT" verify
.\mvnw.cmd verify
Pop-Location

Push-Location frontend
npm.cmd ci
npm.cmd run lint
npm.cmd test -- src/test/budget-input.test.ts src/test/budget-simulator.test.tsx src/test/budget-races.test.tsx
npm.cmd test
npm.cmd run build
npx.cmd playwright install chromium
$env:D3_LIVE = "0"
npx.cmd playwright test e2e/optimizer-budget.spec.ts --project=chromium
Pop-Location
```

Nếu `npm ci` có thể ảnh hưởng dev server đang dùng, chạy trong bản làm việc thử riêng cùng nội dung, hoặc dùng `node_modules` đã đúng lockfile. Nếu môi trường Python có xung đột sẵn, tạo venv 3.11 riêng trong thư mục tạm và chạy cùng lệnh bằng đường dẫn đó. Không hạ phiên bản thư viện dùng chung để bỏ qua lỗi. Không sửa các test cũ chỉ để làm xanh bộ test.

### 12.2. Chạy cả hệ thống trên máy thử

Các cổng thử cần trống là 55433, 8001, 8080, 5173. Kiểm tra bằng `Get-NetTCPConnection -State Listen -LocalPort 55433,8001,8080,5173 -ErrorAction SilentlyContinue`. Không dừng tiến trình của người dùng. Nếu cổng đã có ứng dụng khác thì chạy trong môi trường thử tách biệt hoặc ghi lại phần kiểm thử bị chặn. Không dùng backend đang nối database làm việc để chạy test live. Các lệnh dưới đây không cần chỉnh file `.env`.

**Cửa sổ A** chạy Python thật với bộ giải, bật mock cho các tính năng Gemini khác.

```powershell
Set-Location C:\AI\ecoTraceGlobal\ai-service
$env:MOCK_MODE = "true"
$env:DATABASE_URL = "sqlite:///" + (Join-Path $env:TEMP "ecotrace-d3-api.db").Replace("\", "/")
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8001
```

**Cửa sổ B** khởi tạo PostgreSQL thử riêng trên loopback và chạy Java. Giữ cửa sổ này để dừng đúng container vừa tạo sau test.

```powershell
Set-Location C:\AI\ecoTraceGlobal\backend
$env:DB_USER = "ecotrace_d3"
$env:DB_PASSWORD = [guid]::NewGuid().ToString("N")
$env:DB_URL = "jdbc:postgresql://127.0.0.1:55433/ecotrace_d3"
$env:AI_SERVICE_URL = "http://127.0.0.1:8001"
$env:SPRING_PROFILES_ACTIVE = "dev"
$env:POSTGRES_PASSWORD = $env:DB_PASSWORD
$d3Container = docker run --rm -d -p 127.0.0.1:55433:5432 -e POSTGRES_DB=ecotrace_d3 -e POSTGRES_USER=ecotrace_d3 -e POSTGRES_PASSWORD postgres:16-alpine
if ($LASTEXITCODE -ne 0 -or -not $d3Container) { throw "Không tạo được PostgreSQL thử" }
$ready = $false
for ($i = 0; $i -lt 60; $i++) {
    docker exec $d3Container pg_isready -h 127.0.0.1 -U ecotrace_d3 -d ecotrace_d3
    if ($LASTEXITCODE -eq 0) { $ready = $true; break }
    Start-Sleep -Seconds 1
}
if (-not $ready) { throw "PostgreSQL thử chưa sẵn sàng" }
.\mvnw.cmd spring-boot:run
```

**Cửa sổ C** chạy giao diện qua proxy của [Vite](../frontend/vite.config.ts).

```powershell
Set-Location C:\AI\ecoTraceGlobal\frontend
$env:VITE_API_BASE_URL = "/api/v1"
npm.cmd run dev -- --host localhost --strictPort
```

**Cửa sổ D** xác nhận Python và chạy test trình duyệt. Đợi Java báo đã khởi động và Flyway đã chạy xong.

```powershell
Set-Location C:\AI\ecoTraceGlobal
Invoke-RestMethod http://127.0.0.1:8001/health
$body = Get-Content -Raw -Encoding UTF8 .\ai-service\tests\fixtures\d3\solve-request.json
Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8001/ai/plan -ContentType "application/json" -Body $body | ConvertTo-Json -Depth 8
Push-Location frontend
$env:E2E_BASE_URL = "http://localhost:5173"
$env:D3_LIVE = "1"
npx.cmd playwright test e2e/optimizer-budget.spec.ts --project=chromium --workers=1
Pop-Location
git diff --check
git status --short
```

Dùng `http://localhost:5173/optimizer`. Sau khi thu bằng chứng, nhấn Ctrl+C trong các cửa sổ A, B, C đã khởi chạy cho test. Trong đúng cửa sổ B chạy `docker stop $d3Container` để dừng container tạm có `--rm`. Không động tới PostgreSQL hoặc volume nào khác. Đóng các cửa sổ thử để xóa biến môi trường phiên.

## 13. Điều kiện hoàn thành và bàn giao

- [ ] API cũ, màn hình tối ưu cũ, P4, M1, P3, B5 và M2 có sẵn trên nhánh vẫn hoạt động. Diff nhỏ, không chỉnh giá, nguồn, migration hoặc hợp đồng ngoài D3.
- [ ] Bộ giải thật qua Python đạt 14 mốc và 100 bài toán nhỏ ở cả hai mục tiêu. Có ca kiểm chứng khi không đủ vốn, không đủ dữ liệu, hết giờ và mục tiêu không khả thi.
- [ ] Spring xác thực đúng quyền và xưởng, tự lấy D1/D2, kiểm lại kết quả, giữ nguyên D2, hoạt động và báo cáo. Không rò dữ liệu khi đổi tài khoản hoặc kỳ.
- [ ] Giao diện phản hồi ngay khi kéo. Không ghi đè kết quả mới bằng request cũ. VI/EN, bàn phím, màn hình hẹp, cảnh báo giả định và nút thử lại đều được kiểm tra.
- [ ] Có kết quả tích hợp thật qua PostgreSQL → Java → FastAPI → OR-Tools → React, gồm 2 kích thước màn hình, số POST/PUT và p50/p95. Nếu chưa chạy được, đánh dấu phần đó chưa xác minh và nêu lỗi cụ thể. Không gọi mock trình duyệt là kiểm thử toàn hệ thống.
- [ ] `docs/d3-kiem-thu.md` ghi phiên bản, lệnh, số pass/fail/skip từng bộ, trường hợp dùng giả lập, các mốc đo được so với mục 9, giới hạn mô hình và đường dẫn ảnh cục bộ. Một test với solver thật nhưng giá giả định vẫn phải nêu rõ cả hai sự kiện.
- [ ] Báo cho Hoàng các file thay đổi theo Python, Java, React, test và tài liệu. Kèm ví dụ 50 → 100 → 200 triệu, cách chạy tay, lỗi còn lại, phần cần phối hợp với Thắng và Vanh. Chỉ rõ cho Hoàng hợp đồng mục 6 để Vanh tái sử dụng số liệu cho D5.
- [ ] Kiểm tra cả file mới chưa theo dõi. Không đưa `.env`, khóa API, token đăng nhập, DB, ảnh chứa thông tin nhạy cảm, `.venv`, `node_modules`, `target`, `dist`, cache, báo cáo Playwright hay file build vào commit. Giữ mã nguồn kiểm thử và fixture tổng hợp trong danh sách bàn giao.
