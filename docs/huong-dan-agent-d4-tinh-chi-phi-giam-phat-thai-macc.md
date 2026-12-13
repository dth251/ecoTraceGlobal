# D4 · Tính chi phí giảm phát thải và bàn giao dữ liệu MACC

**Đặc tả triển khai cho agent · EcoTrace Global · Phần Hoàng · 24/12/2026 theo kế hoạch tuần 3**

Đọc hết tài liệu trước khi sửa mã. Đây là yêu cầu cho lần build tiếp theo. Các con số trong tài liệu là **đáp án kỳ vọng** trên dữ liệu giả định của dự án. Ghi kết quả chạy thực tế riêng trong `docs/d4-kiem-thu.md` khi xây xong.

## 1. Kết quả Hoàng cần bàn giao

Khi người dùng đổi ngân sách trên trang **Tối ưu**, D3 chọn các giải pháp và số lượng. D4 trả thêm dữ liệu để Vanh vẽ đường cong chi phí giảm phát thải (MACC) cho **đúng kế hoạch vừa chọn**. Người kiểm tra cần trả lời được ba câu hỏi.

1. Mỗi giải pháp được chọn dự kiến giảm bao nhiêu tấn CO₂e mỗi năm?
2. Sau khi phân bổ vốn đầu tư theo tuổi thọ và trừ tiền tiết kiệm, mỗi tấn giảm được có chi phí bao nhiêu đồng?
3. Nếu xếp từ chi phí thấp nhất lên cao nhất, đến cuối mỗi giải pháp đã giảm cộng dồn bao nhiêu tấn mỗi năm?

Ví dụ, số liệu giả định V15 với ngân sách 100 triệu đồng cho kết quả sau. Mỗi dòng là **một cột** mà Vanh sẽ vẽ. Đọc theo chiều từ trái sang phải.

| Giải pháp D3 đã chọn | Số lượng thực tế | Rộng, t CO₂e/năm | Cao, VND/t CO₂e | Khoảng trên trục X, t CO₂e/năm |
|---|---:|---:|---:|---:|
| Biến tần | 3 động cơ × 10 kW | 14,8488 | −2.619.202 | 0 → 14,8488 |
| Đèn LED | 100 bộ | 6,68196 | −2.513.694 | 14,8488 → 21,53076 |
| Điện mặt trời | 2 kWp | 1,60862 | −2.490.209 | 21,53076 → 23,13938 |

Cột đầu tiên cho biết ba động cơ cùng giảm 14,8488 tấn/năm. Theo giả định của danh mục, tiền tiết kiệm mỗi năm lớn hơn phần vốn phân bổ cho năm đó, tương đương tiết kiệm ròng khoảng 2.619.202 đồng trên mỗi tấn giảm được. Doanh nghiệp vẫn cần bỏ vốn ban đầu. Khoảng cuối cùng kết thúc ở **23,13938 tấn/năm**, đúng bằng `23.139,38 kg/năm` của D3.

### Ranh giới công việc

| Quyết định | Thực hiện |
|---|---|
| Phần của Hoàng | Tính và kiểm tra các cột MACC, trả trong phản hồi D3, khai báo kiểu TypeScript, cung cấp hàm ghép cột với thông tin giải pháp, bộ đáp án, kiểm thử API và trình duyệt, hướng dẫn bàn giao cho Vanh. |
| Phần của Vanh | Vẽ cột có độ rộng thay đổi, giao diện, chú thích, tooltip, bảng thay thế và bản dịch. Lượt này chưa thêm thành phần giao diện. Mục 8 chốt dữ liệu và cách dùng. |
| Tập giải pháp | Chỉ các dòng `items` đã được Spring kiểm tra của cùng một kết quả D3. Mỗi mã đúng một cột. Không vẽ tiềm năng toàn danh mục hay tự giả định số lượng tối đa. |
| Điểm tích hợp | Thêm duy nhất trường cấp gốc `macc` vào `PlanResponse` của `POST /api/v1/periods/{periodId}/optimizer/plan`. Dùng cả hai chế độ và mọi cơ sở hợp lệ của D3. Không thêm nút, endpoint, query hay lần gọi HTTP để tính D4. |
| Phương pháp | Tái sử dụng phép tính D1, vốn chia đều theo tuổi thọ, chưa chiết khấu. Không thêm lãi suất, thuế, giá carbon, NPV, chi phí bảo trì giả định, giá trị thu hồi, tăng giá điện hay quy đổi ngoại tệ. |
| Ràng buộc | Giữ nguyên D1–D3, B7 và toàn bộ luồng cũ. Không tối ưu lại theo MACC, không thay đổi số lô, thứ tự `items`, mục tiêu, mức cơ sở, tổng hay cảnh báo D3. Không làm D5, D6, Gemini, huấn luyện, migration hoặc lưu kế hoạch. |
| Dữ liệu | Đọc danh mục của cùng lần chạy. Giữ tên, nguồn, cờ giả định và giả thiết của từng dòng. Không dùng số trong tài liệu làm giá trị mặc định khi chạy. Không thay dữ liệu thật bằng V15. |

**Điểm hoàn thành phần Hoàng** là API, mã đọc dữ liệu dành cho Vanh, các kiểm thử và báo cáo. Bài kiểm tra trên trình duyệt xác minh phản hồi mạng và màn hình D3 hiện hữu. Không báo đã hoàn thành biểu đồ hay đánh dấu xong toàn bộ D4.

## 2. Mốc mã nguồn và thứ tự đọc

Tài liệu lập ngày 13/12/2026 trên nhánh `D4--Tính-chi-phí-giảm-phát-thải-MACC` tại `284982b`, đã có D3 qua PR #11. Bản `origin/main` được kiểm tra tại `f892294` có thêm B7 qua PR #12. Mã của bộ giải Python, gói Java `optimizer` và thư mục trang `optimizer` giống nhau ở hai mốc. Không tự di chuyển nhánh, merge, rebase, reset, stash, commit hay push. Dùng nhánh được giao, giữ thay đổi có sẵn của người dùng. Nếu D4 đã có một phần, mở rộng đúng vị trí hiện hữu, tránh tạo luồng thứ hai.

Chạy ở gốc dự án trước khi sửa.

```powershell
Set-Location C:\AI\ecoTraceGlobal
git status --short --branch
git log -1 --oneline
git log -1 --oneline origin/main
git diff --name-only HEAD origin/main -- backend/src/main/java/com/ecotrace/optimizer ai-service/app/services/planner.py frontend/src/pages/optimizer frontend/src/types/planner.ts
git grep -n -E 'costPerTonneCo2eVnd|new PlanResponse|record PlanResponse|interface PlanResponse|class PlannerResponse|class PlannerOption|[Mm]acc' -- backend/src ai-service/app frontend/src frontend/e2e
```

| Đọc theo thứ tự | Dữ kiện phải xác nhận |
|---|---|
| [Phân công](task-backlog.md#L169), [kế hoạch Hoàng](ke-hoach-hoang.md#L177), [thiết kế D3](huong-dan-agent-d3-mo-phong-ngan-sach.md), [kết quả D3](d3-kiem-thu.md) | Hoàng tính, Vanh vẽ. D3 có hai chế độ và ngân sách có thể bằng 0. |
| [V11](../backend/src/main/resources/db/migration/V11__abatement_options.sql), [V15](../backend/src/main/resources/db/migration/V15__textile_pilot_factors_and_options.sql), [AbatementOptionDto](../backend/src/main/java/com/ecotrace/optimizer/option/AbatementOptionDto.java), [AbatementOptionIT](../backend/src/test/java/com/ecotrace/optimizer/AbatementOptionIT.java) | V11 chứa tuổi thọ. V15 cập nhật ba giải pháp điện còn là giả định. DTO đã tính hai chỉ số cho từng đơn vị. |
| [PlannerInputs](../backend/src/main/java/com/ecotrace/optimizer/plan/PlannerInputs.java), [PlannerDtos](../backend/src/main/java/com/ecotrace/optimizer/plan/PlannerDtos.java), [PlannerService](../backend/src/main/java/com/ecotrace/optimizer/plan/PlannerService.java) | `Snapshot.candidates` đã có `Candidate.option()` kiểu `AbatementOptionDto`. `validateSelection` kiểm tra lựa chọn, `toItem` nhân theo số đơn vị, `totals` cộng từ từng dòng. |
| [PlannerController](../backend/src/main/java/com/ecotrace/optimizer/plan/PlannerController.java), [PlannerClient](../backend/src/main/java/com/ecotrace/optimizer/plan/PlannerClient.java), [schemas.py](../ai-service/app/schemas.py), [planner.py](../ai-service/app/services/planner.py) | Request chặt chẽ, kỳ và quyền theo D3. Python nhận các giới hạn, chi phí vốn và lượng giảm được quy đổi thành số nguyên, trả `status` và `selection[{code,lots}]`. |
| [Kiểu dữ liệu](../frontend/src/types/planner.ts), [client](../frontend/src/api/optimizer.ts), [useBudgetPlan](../frontend/src/pages/optimizer/useBudgetPlan.ts), [BudgetSimulator](../frontend/src/pages/optimizer/BudgetSimulator.tsx) | React đã có toàn bộ `PlanResponse` trong `state.data` khi `kind === "ready"`. Không tạo state hoặc cache riêng cho D4. |
| [Bảng 14 mốc](../ai-service/tests/fixtures/d3/budgets.json), [test dịch vụ](../backend/src/test/java/com/ecotrace/optimizer/plan/PlannerServiceTest.java), [test PostgreSQL](../backend/src/test/java/com/ecotrace/optimizer/plan/PlannerIT.java), [Playwright D3](../frontend/e2e/optimizer-budget.spec.ts) | Tái sử dụng dữ liệu, thiết lập và kiểm tra hồi quy có sẵn. |

### Vì sao phần tính nằm ở Spring

Bản kế hoạch ban đầu gợi ý `planner.py`. Sau khi D3 được triển khai, Python không nhận tuổi thọ hay khoản tiết kiệm và cũng không biết số đơn vị tính giá cho mỗi lô. Spring có đủ dữ liệu trong `Snapshot` và đã tính các chỉ số D1 bằng `BigDecimal`. Đặt D4 trong `optimizer/plan` ngay sau khi kiểm tra kết quả bộ giải, dùng lại `AbatementOptionDto.from` qua `Candidate.option()`. Giữ nguyên `POST /ai/plan`, `SolverRequest`, `SolverResponse` và các fixture của Python. Chạy test Python để kiểm chứng tính tương thích.

## 3. Danh sách tệp và thứ tự build

Gọi `J` là `backend/src/main/java/com/ecotrace/optimizer/plan/` và `T` là `backend/src/test/java/com/ecotrace/optimizer/plan/`. Các đường dẫn bắt đầu bằng `J/` và `T/` dùng hai tiền tố đó.

| Thứ tự | Tệp | Công việc |
|---:|---|---|
| 1 | `J/PlannerDtos.java`, `frontend/src/types/planner.ts` | Bổ sung kiểu và trường theo mục 4. Giữ nguyên kiểu cũ. Khi thay constructor record, cập nhật ngay hai nơi tạo `new PlanResponse(...)` trong service và controller test. |
| 2 | `T/PlanMaccTest.java` **mới** | Viết trước các test phép tính, thứ tự, biên và bất biến ở mục 6–7. Chạy thấy thất bại đúng do thiếu D4 trước khi hoàn thiện logic. |
| 3 | `J/PlanMacc.java` **mới**, `J/PlannerService.java` | Dựng cột từ snapshot đã có, nối vào lần trả response duy nhất theo mục 5. |
| 4 | `T/PlannerServiceTest.java`, `T/PlannerControllerTest.java`, `T/PlannerInputsTest.java`, `T/PlannerIT.java` | Kiểm hai mục tiêu, tính tương thích D3, JSON, quyền, dữ liệu thật từ PostgreSQL thử, cột bị loại. |
| 5 | `frontend/src/pages/optimizer/planMacc.ts` **mới**, `frontend/src/test/plan-macc.test.ts` **mới**, `frontend/src/test/budget-races.test.tsx` | Hàm đọc dữ liệu thuần không phụ thuộc React, Vitest, kiểm phản hồi cũ. |
| 6 | `frontend/e2e/optimizer-budget.spec.ts` | Bổ sung kiểm tra vào lượt chạy D3 thật đang có, giữ nguyên ca mạng giả lập cũ. Không tạo thêm tài khoản hoặc thêm service để lấy MACC. |
| 7 | `docs/d4-kiem-thu.md` **mới**, `docs/task-backlog.md` | Báo cáo theo mục 11. Ở backlog chỉ cập nhật dòng D4 thành `[~]` khi bắt đầu triển khai nếu còn `[ ]`, ghi rõ tiến độ từng phần khi bàn giao. Giữ nguyên trạng thái đã tiến xa hơn và mọi phần của Vanh. |

Không cần thêm thư viện, sửa `pom.xml`, `package.json`, lockfile, CI hay schema DB. Không thay logic `AbatementOptionDto`, `PlannerInputs`, `PlannerClient`, `PlannerController`, `useBudgetPlan` hay `BudgetSimulator`. Bất cứ thay đổi ngoài danh sách do mã nền đã dịch chuyển phải giữ phạm vi tương đương và nêu lý do trong báo cáo.

## 4. Hợp đồng HTTP chốt cho D4

### 4.1. Request D3 giữ nguyên

Gửi JSON tới `POST /api/v1/periods/{periodId}/optimizer/plan`, dùng JWT của phiên đăng nhập có vai trò `OWNER` hoặc `EDITOR`. Dùng ID kỳ trên đường dẫn và ID xưởng trong body do môi trường thử cấp. UUID minh họa dưới đây phải được thay bằng `facility.id` đã tạo. Ví dụ cho kỳ năm 2026, điện lưới 400.000 kWh.

```json
{
  "facilityId": "11111111-1111-4111-8111-111111111111",
  "mode": "MAX_REDUCTION",
  "basis": "INVENTORY",
  "budgetVnd": 100000000,
  "roofAreaM2": 60,
  "ledCount": 100,
  "motorCount": 3,
  "motorKwEach": 10,
  "oilBoilerTph": 0
}
```

Không thêm `macc`, giá đầu tư, tuổi thọ, số tấn hay thứ tự cột vào request. Nếu client tự gửi, parser nghiêm của D3 tiếp tục trả `400 VALIDATION_ERROR`. Cơ sở `INVENTORY` dùng kỳ đủ 12 tháng, `PROJECT_MONTHS` dùng kỳ 1–11 tháng trọn vẹn đã quy năm ở D3, `EQUIPMENT_ONLY` chỉ dùng với `MAX_REDUCTION`. Giữ quy tắc mục tiêu và trần của D3.

### 4.2. Đầu ra mới

Chỉ thêm `MaccCurve macc` ở cuối `PlannerDtos.PlanResponse` sau `PlanTotals totals`. Giữ `@JsonInclude(NON_NULL)` của response. Tạo các kiểu lồng trong `PlannerDtos` sau đây. Import `JsonInclude` và `BigDecimal` đã có. Áp dụng `NON_NULL` tường minh cho hai record mới để cả mapper kiểm thử và ứng dụng đều bỏ khóa có giá trị null.

```java
public enum MaccStatus { READY, OUT_OF_RANGE }

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MaccBar(
        String code,
        int lifetimeYears,
        BigDecimal annualReductionTonnes,
        BigDecimal startTonnes,
        BigDecimal endTonnes,
        BigDecimal costPerTonneCo2eVnd,
        BigDecimal simplePaybackYears
) {}

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MaccCurve(
        MaccStatus status,
        List<MaccBar> bars,
        BigDecimal totalReductionTonnes
) {}
```

Các kiểu bổ sung trong `frontend/src/types/planner.ts` như sau. Trong interface `PlanResponse` hiện có thêm đúng dòng `macc?: MaccCurve | null;`. Trường tùy chọn cho phép đọc backend D3 cũ và fixture hiện tại.

```typescript
export interface MaccBar {
  code: string;
  lifetimeYears: number;
  annualReductionTonnes: number;
  startTonnes: number;
  endTonnes: number;
  costPerTonneCo2eVnd: number;
  simplePaybackYears?: number | null;
}

export type MaccCurve =
  | { status: "READY"; bars: MaccBar[]; totalReductionTonnes: number }
  | { status: "OUT_OF_RANGE"; bars: []; totalReductionTonnes?: never };
```

**Mẫu JSON chính xác của phần bổ sung** cho trường hợp 100 triệu. Ghép trường này vào object D3 hiện tại. Tất cả số công khai là JSON number. Thứ tự khóa và số 0 thừa sau dấu thập phân không ảnh hưởng giá trị.

```json
{
  "macc": {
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
}
```

`code` tham chiếu đúng một `PlanItem.code` trong cùng response. Lấy `nameVi`, `nameEn`, `lots`, `units`, `unit`, `investmentVnd`, `annualSavingVnd`, `annualReductionKg`, `roofUsedM2`, `source`, `assumption` và `assumptions` từ dòng đó. Không sao chép các trường này sang JSON của từng cột. Tên và nguồn có thể thay đổi, liên kết chỉ bằng mã. Thứ tự `items` là LED, mặt trời, biến tần trong ví dụ. Ghép theo vị trí sẽ gán nhầm cả ba tên.

### 4.3. Trạng thái và lỗi

| Đầu ra D3 hoặc tình huống | Kết quả bắt buộc |
|---|---|
| `OPTIMAL` hoặc `FEASIBLE`, có lựa chọn hợp lệ | HTTP 200. `macc.status="READY"`, đầy đủ một cột cho mỗi dòng. `FEASIBLE` vẫn có `OPTIMUM_UNPROVEN`. Không gọi nghiệm này là tối ưu. |
| Có nghiệm, `items=[]` | HTTP 200. `macc={"status":"READY","bars":[],"totalReductionTonnes":0}`. Giữ tổng 0, tiền dư và `NO_SELECTION` của D3. Ngân sách 0 vẫn có thể chọn giải pháp vốn 0 nếu dữ liệu cho phép. Dựa vào `items`. |
| `MIN_COST` không đạt mục tiêu, `INFEASIBLE` | HTTP 200, `items=[]`, `targetMet=false`, bỏ cả `totals` và `macc`. Không tạo kế hoạch rỗng giả. |
| `MAX_REDUCTION` có nghiệm nhưng `targetMet=false` | Vẫn trả MACC của kế hoạch đang có. Mục tiêu lưu ở D2 trong chế độ này chỉ dùng để so sánh. |
| Chỉ chỉ số mới vượt giới hạn ở mục 5 | Giữ nguyên kết quả D3 HTTP 200, trả `macc={"status":"OUT_OF_RANGE","bars":[]}`, bỏ tổng tấn của D4. Không cắt bớt cột hay thay giá trị bằng 0. |
| D3 đã phát hiện lỗi đầu vào, quyền, cơ sở, danh mục hoặc bộ giải | Giữ nguyên HTTP, mã lỗi và cấu trúc lỗi cũ. Không trả `macc` và không lấy kết quả trước đó để thay. |

## 5. Thuật toán Spring và phép tính

### 5.1. Một nguồn số liệu

Dùng `BigDecimal` cho toàn bộ tiền, lượng giảm, tọa độ và so sánh tài chính. Đơn vị trong công thức D1 là **một đơn vị tính giá**.

| Ký hiệu | Giá trị |
|---|---|
| C | `option.capexPerUnitVnd()`, tiền đầu tư ban đầu, VND/đơn vị |
| L | `option.lifetimeYears()`, số năm sử dụng, số nguyên dương |
| S | `option.annualSavingPerUnitVnd()`, tiền tiết kiệm hằng năm, có thể âm hoặc bằng 0 |
| R | `option.annualCo2eReductionKgPerUnit()`, kg CO₂e giảm/năm/đơn vị |
| U | `item.units()`, số đơn vị tính giá D3 thực sự chọn, bằng `lots × unitsPerLot` |

Công thức đối chiếu bên dưới đã có trong `AbatementOptionDto.from`. Mã chạy của D4 đọc trực tiếp giá trị đầu ra. Chỉ dùng công thức khi tính tay và lập đáp án độc lập.

```text
tấn giảm/năm/đơn vị   = R / 1000                     (MathContext.DECIMAL64)
vốn phân bổ/năm       = C / L                        (MathContext.DECIMAL64)
chi phí ròng/năm      = vốn phân bổ/năm − S
chi phí/tấn           = chi phí ròng/năm / (R/1000)  (scale 0, HALF_UP, khi R > 0)
hoàn vốn đơn giản     = C / S                        (scale 2, HALF_UP, khi S > 0)
rộng của cột          = item.annualReductionKg / 1000 = U × R / 1000
```

- Dùng `option.costPerTonneCo2eVnd()` cho chiều cao, `option.simplePaybackYears()` cho hoàn vốn riêng và `option.lifetimeYears()` cho tuổi thọ. Giữ dấu âm, dương và số 0. Không lấy trị tuyệt đối để xếp hạng.
- Với `U > 0`, cả tử và mẫu của chi phí/tấn đều tỷ lệ với U. Vì thế chỉ tăng chiều rộng theo số lượng. Không nhân chiều cao hay thời gian hoàn vốn với số lô. Không dùng `totals.simplePaybackYears` cho từng giải pháp hoặc cộng số năm hoàn vốn lại với nhau.
- `S = 0` hoặc `S < 0` vẫn tính chi phí/tấn, bỏ `simplePaybackYears`. `S < 0` nghĩa là chi phí vận hành tăng. `C = 0` và `S > 0` thì hoàn vốn bằng số 0. Khi chi phí làm tròn thành 0, cột vẫn chiếm chiều rộng trên trục X.
- `R = 0` cho chỉ số chi phí/tấn null ở D1. D3 đã loại mã đó trước khi gọi bộ giải với cảnh báo `ZERO_REDUCTION`. Không tự tạo cột rộng 0. `L <= 0`, C hoặc R âm là lỗi `422 INVALID_CATALOG` đã được kiểm ở `PlannerInputs` cho mã được hỗ trợ. Không chia trước bước kiểm tra.
- Cột biểu diễn lượng giảm dự kiến của một năm theo mô hình D3. Không nhân thêm tuổi thọ, số tháng, số giờ, hệ số điện, mục tiêu %, số lô hay tỷ lệ với ngân sách còn dư. Không lấy diện tích cột đã làm tròn để tính lại tiền tiết kiệm hoặc vốn đầu tư.

### 5.2. Nối vào D3

1. Trong `PlannerService.plan` giữ nguyên `inputs.load`, nhánh không có ứng viên, `client.solve`, `validateSelection`, `totals`, `warnings`, mục tiêu và tất cả xử lý lỗi. Sau khi có `items` và `totals`, tính `var macc = solved.status() == Status.INFEASIBLE ? null : PlanMacc.build(snapshot.candidates(), items, totals);`. Truyền `macc` ở cuối constructor `PlanResponse`.
2. Tạo `final class PlanMacc` phạm vi package, constructor private. Duy nhất một hàm vào `static MaccCurve build(List<PlannerInputs.Candidate> candidates, List<PlannerDtos.PlanItem> items, PlannerDtos.PlanTotals totals)`. Không tạo bean, repository, trạng thái chia sẻ, log payload, tác vụ async hay giao dịch DB mới.
3. Lập bảng tra `code → candidate.option()` từ snapshot của request. Tạo danh sách tạm riêng ghép mỗi `PlanItem` với option cùng mã. Dùng record private `Entry(PlanItem item, AbatementOptionDto option)`. Không sắp lại `items` hay danh sách ứng viên gốc. Các ứng viên không được chọn không đóng góp bất kỳ giá trị nào, kể cả kiểm tra vượt phạm vi của D4.
4. Kiểm tra các bất biến đầu vào theo mục 5.3. Sắp `Entry` theo `option.costPerTonneCo2eVnd()` tăng dần bằng `BigDecimal.compareTo`. Khi bằng nhau sau làm tròn, dùng `item.code().compareTo(...)` tăng dần, có phân biệt hoa thường. Không gộp cột, không xếp theo tên bản dịch, thời gian hoàn vốn, hiệu quả tuyệt đối hay giá chưa làm tròn.
5. Khởi tạo `cursor = BigDecimal.ZERO`. Với từng entry sau sắp xếp, tính `width = item.annualReductionKg().movePointLeft(3)`, `start = cursor`, `end = start.add(width)`. Tạo `MaccBar` theo mục 4, cập nhật `cursor = end`. Không dùng `double`, `Math.round`, scale 2 hay chuỗi đã định dạng để tạo tọa độ.
6. Kiểm tra `cursor.movePointRight(3).compareTo(totals.annualReductionKg()) == 0`. Hoàn tất kiểm tra phạm vi. Trả `new MaccCurve(MaccStatus.READY, List.copyOf(bars), cursor)` hoặc trạng thái ngoài phạm vi đã chốt. Với danh sách rỗng, cũng kiểm tra tổng, trả 0 đúng nghĩa. Số cột hiện tại tối đa 4 theo hợp đồng D3. Không cắt mảng nếu phát hiện dữ liệu bất hợp lệ.
7. Tất cả tham số đến từ cùng giao dịch đọc snapshot của D3. Không truy vấn lại `GET /optimizer/options` trong luồng sản phẩm. Không gọi FastAPI lần thứ hai. Trường hợp D3 không có ứng viên tiếp tục không gọi FastAPI.

### 5.3. Tính toàn vẹn và phạm vi số

| Tình huống | Quyết định xử lý |
|---|---|
| Python trả trạng thái hoặc mã sai, trùng mã, sai thứ tự D3, số lô ngoài giới hạn hay vượt trần | Để `PlannerService.validateSelection` chặn trước D4 bằng `PlannerClient.invalidResponse()`, HTTP 502 `INVALID_PLANNER_RESPONSE`. |
| Phát hiện trùng mã trong bảng tra, trường option sai điều kiện D1, tuổi thọ không dương, chỉ số cost null dù lượng giảm dương, payback âm hoặc thiếu khi S dương | Dữ liệu nội bộ bất nhất. Sản phẩm vẫn ưu tiên validation D3. Với trường hợp lọt đến `PlanMacc`, ném `new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_CATALOG", "Invalid solution catalog entry")`. Không trả lỗi raw và không bỏ dòng. |
| Item lặp, không tìm được option theo mã, thiếu totals khi đã vào build, lượng giảm của item không dương, `units × R` khác `item.annualReductionKg` hoặc tổng tấn khác tổng D3 | Phòng vệ bằng `PlannerClient.invalidResponse()`. Không thay đổi kết quả bộ giải để bù sai số. So sánh số với `compareTo` thay cho `equals`. |
| Đầu vào hoặc tổng D3 vượt miền đã có | Giữ `422 PLANNER_RANGE` từ D3. Đây là bước xảy ra trước D4. |
| D3 hợp lệ nhưng `abs(costPerTonneCo2eVnd) > 9007199254740991` hoặc phần nguyên tuyệt đối của payback có mặt vượt ngưỡng đó | Dùng quy tắc phần nguyên của `PlannerService.checked`, `abs().setScale(0, DOWN)`. Riêng trường mới thì trả `OUT_OF_RANGE` ở mục 4.3, không làm mất kết quả D3. |
| Hai tọa độ khác nhau có thể nhập một khi đọc bằng JavaScript | Sau khi đã tính chính xác bằng `BigDecimal`, chỉ ở bước kiểm tra khả năng hiển thị, so sánh `end.doubleValue() > start.doubleValue()` và các giá trị phải hữu hạn. Nếu một khoảng bị co thành 0 khi chuyển đổi, trả `OUT_OF_RANGE` cho cả đường. Không dùng kết quả chuyển đổi này để tính tiền, sắp thứ tự hoặc cộng dồn. |

Dùng một cờ cục bộ cho tình huống vượt phạm vi của riêng D4. Kiểm xong tính toàn vẹn của tất cả các dòng và tổng trước khi quyết định trả `OUT_OF_RANGE`. Không bắt chung `Exception` rồi giả vờ có nghiệm rỗng. Khi Spring bỏ trường null, API không phát sinh `NaN`, `Infinity`, chuỗi "null" hay chuỗi tiền có dấu phân cách.

## 6. Đáp án tính tay độc lập

### 6.1. Ca A và các trường hợp biên

Dùng mock `AbatementOption` đi qua `AbatementOptionDto.from`, một đơn vị, tên mã hợp lệ `LED_LIGHTING` cho test đơn. Mã A chỉ là ký hiệu giải thích. Không chèn A/B vào cơ sở dữ liệu hay danh sách `PlannerCode`. `L=10` và `R=4000 kg/năm`, trừ khi dòng nêu khác. Trong bảng, “bỏ” nghĩa là Java null và không có khóa đó trong JSON.

| Ca | Vốn C (VND) | Tiết kiệm S (VND/năm) | R (kg/năm) | VND/t CO₂e | Hoàn vốn (năm) |
|---|---:|---:|---:|---:|---:|
| A | 40.000.000 | 6.000.000 | 4.000 | −500.000 | 6,67 |
| Hòa vốn theo tuổi thọ | 40.000.000 | 4.000.000 | 4.000 | 0 | 10 |
| Tiết kiệm ít | 40.000.000 | 2.000.000 | 4.000 | 500.000 | 20 |
| Không tiết kiệm | 40.000.000 | 0 | 4.000 | 1.000.000 | bỏ |
| Tăng chi phí vận hành | 40.000.000 | −2.000.000 | 4.000 | 1.500.000 | bỏ |
| Không tốn vốn | 0 | 6.000.000 | 4.000 | −1.500.000 | 0 |
| Không giảm phát thải | 40.000.000 | 6.000.000 | 0 | bỏ, không có cột | 6,67 tại D1 |
| Chi phí đúng +0,5 | 10 | 0 | 2.000 | 1 | bỏ |
| Chi phí đúng −0,5 | 10 | 2 | 2.000 | −1 | 5 |

Ca A có vốn quy năm 4 triệu, chi phí ròng −2 triệu, chia 4 tấn bằng −500.000 VND/t. Chọn ba đơn vị A thì vốn 120 triệu, tiết kiệm 18 triệu/năm, rộng 12 tấn/năm, chiều cao vẫn −500.000 và hoàn vốn 6,67 năm.

Kiểm thứ tự riêng với 3 mã theo alphabet D3. Dùng cùng vốn 40 triệu, R = 4.000 kg và L = 10 cho từng mã. Cho `LED_LIGHTING` tiết kiệm 6.000.000, `SOLAR_ROOFTOP` tiết kiệm 6.000.001 và `VFD_MOTOR` tiết kiệm 8.000.000. Dù mặt trời có chi phí chính xác −500.000,25, hai chi phí công khai bằng −500.000. Thứ tự cột phải là `VFD_MOTOR → LED_LIGHTING → SOLAR_ROOFTOP` với mốc cuối 4, 8, 12. Giữ `items` ở thứ tự mã ban đầu.

### 6.2. Danh mục chuẩn trên DB mới chạy migration tới V15 trở lên tại mốc đã đọc

Dùng các giá trị này trong **test và báo cáo**. Khi dữ liệu thực tế khác, ghi nguồn và phiên bản mới, chạy kiểm tra với DB thử từ migration của repo. Không cập nhật DB người dùng để ép khớp bảng.

| Mã | Đơn vị | C | S | R (kg) | L (năm) | VND/t CO₂e | Năm hoàn vốn |
|---|---|---:|---:|---:|---:|---:|---:|
| `BIOMASS_BOILER` | t/h hơi | 2.000.000.000 | 2.400.000.000 | 804.000 | 15 | −2.819.237 | 0,83 |
| `VFD_MOTOR` | kW động cơ | 1.700.000 | 1.466.400 | 494,96 | 10 | −2.619.202 | 1,16 |
| `LED_LIGHTING` | bộ đèn | 300.000 | 197.964 | 66,8196 | 10 | −2.513.694 | 1,52 |
| `SOLAR_ROOFTOP` | kWp | 9.500.000 | 2.382.900 | 804,31 | 25 | −2.490.209 | 3,99 |

**Bẫy khi viết test.** Hàm tạo mock trong `PlannerInputsTest.option` đang đặt tuổi thọ 10 cho mọi mã. Khi dùng `solar()` hoặc `boiler()` trong ca V15, ghi đè `getLifetimeYears()` bằng 25 hoặc 15 **trước** khi gọi `AbatementOptionDto.from`. Không sửa công thức để khớp mock sai. Giữ nguyên nguồn giả định của V11/V15.

- `VFD_MOTOR`, 3 lô × 10 kW = 30 kW. `30 × 494,96 / 1000 = 14,8488` tấn. Thử thêm 2 lô × 5,5 kW = 11 kW cho 5,44456 tấn.
- `BIOMASS_BOILER`, một lô công suất 0,5 t/h cho 402 tấn. Thử qua `EQUIPMENT_ONLY` với ngân sách 1.000.000.000 VND, đèn 0, động cơ 0 và 0 kW, mái 0, lò 0,5. Nếu áp `INVENTORY` của xưởng chỉ có điện thì trần DIESEL bằng 0, lò không được chọn.
- Ca 100 triệu trong mục 1 có vốn đầu tư 100.000.000, tiết kiệm 68.554.200/năm, thời gian hoàn vốn tổng 1,46 năm và mái đã dùng 12 m². Kế hoạch còn thiếu 1,60862 tấn so với mục tiêu 24,748 tấn. Cả ba cột nằm dưới trục 0 là kết quả đúng với giả định V15.

### 6.3. Mười bốn mốc khi thay đổi ngân sách

Cùng dữ liệu `INVENTORY` như mục 1, D2 đã lưu mái 60 m², ngân sách 100 triệu, mục tiêu 10% vào 2030. Dùng `ai-service/tests/fixtures/d3/budgets.json` không thay đổi. Bảng dưới dùng dấu chấm thập phân như JSON, dấu gạch nghĩa là không tạo cột. Thứ tự cột có mặt từ trái sang phải là VFD, LED, SOLAR. Các cột số là **độ rộng**, chưa cộng dồn.

| budgetVnd | VFD | LED | SOLAR | totalReductionTonnes |
|---:|---:|---:|---:|---:|
| 0 | – | – | – | 0 |
| 299999 | – | – | – | 0 |
| 300000 | – | 0.0668196 | – | 0.0668196 |
| 10000000 | – | 2.2050468 | – | 2.2050468 |
| 17000000 | 4.9496 | – | – | 4.9496 |
| 50000000 | 9.8992 | 3.5414388 | – | 13.4406388 |
| 80000000 | 14.8488 | 6.4146816 | – | 21.2634816 |
| 81000000 | 14.8488 | 6.68196 | – | 21.53076 |
| 90000000 | 14.8488 | 6.5483208 | 0.80431 | 22.2014308 |
| 99999999 | 14.8488 | 6.6151404 | 1.60862 | 23.0725604 |
| 100000000 | 14.8488 | 6.68196 | 1.60862 | 23.13938 |
| 120000000 | 14.8488 | 6.68196 | 3.21724 | 24.748 |
| 176000000 | 14.8488 | 6.68196 | 8.0431 | 29.57386 |
| 200000000 | 14.8488 | 6.68196 | 8.0431 | 29.57386 |

Với fixture D3, kiểm độc lập `reductionMicroKg / 1_000_000_000` ra tấn/năm. `annualReductionKg / 1000` trong API công khai đã ở kg. Dùng sai một trong hai hệ số sẽ lệch một triệu lần.

## 7. Kiểm thử bắt buộc ở backend

Viết các ca đỏ trước khi nối D4 rồi chạy lại sau từng nhóm thay đổi. Tận dụng JUnit 5, AssertJ, Mockito, MockMvc và Testcontainers sẵn có. Dùng `isEqualByComparingTo` với chuỗi thập phân, không so `double` cho tiền hoặc tọa độ Java. Không sinh đáp án bằng chính hàm đang được kiểm tra.

| Tệp | Ca cần có và điều kiện đạt |
|---|---|
| `PlanMaccTest.java` | Các dòng mục 6.1, số lượng nhân ba, cùng chi phí sau làm tròn, danh sách đầu vào bất biến, đầu vào rỗng, 1 và 4 mã. Thử cột âm, 0, dương trong cùng kết quả, không đảo theo trị tuyệt đối. Kiểm hai mẫu công suất lẻ ở 6.2. |
| `PlanMaccTest.java` | Mỗi mã xuất hiện đúng một lần, không lấy ứng viên chưa chọn. Test tổng lệch một đơn vị nhỏ nhất, mã lạ, thiếu chi phí và trùng mã. Thử `0.00001 kg` cho độ rộng `0.00000001 t` để phát hiện làm tròn sớm. Kiểm danh sách đầu ra chỉ đọc. |
| `PlanMaccTest.java` | Kiểm ngưỡng chính xác ±9.007.199.254.740.991 và thêm 1 về hai phía bằng DTO test. Kiểm riêng payback quá lớn. Cho tổng các mốc còn chính xác ở Java nhưng tọa độ cuối bị trùng nếu đọc dạng số JavaScript, ví dụ cột đầu rộng 900.000.000 tấn, cột sau rộng 0,00000001 tấn. Chỉ với ca này dùng dữ liệu dựng trực tiếp ở lớp tính. Không tạo số bằng literal dấu phẩy động. |
| `PlannerInputsTest.java` | Giảm 0 → không gửi mã đó sang solver, giữ `ZERO_REDUCTION`. Tuổi thọ 0, R âm và vốn âm trả `INVALID_CATALOG`. Kiểm giới hạn mái, số đơn vị mỗi lô, tháng quy năm và mã chưa hỗ trợ của D3 vẫn nguyên. |
| `PlannerServiceTest.java` | Trường hợp 100 triệu khớp toàn bộ mục 4.2 và `items` vẫn theo mã. Thử `FEASIBLE`, `OPTIMAL` rỗng, `INFEASIBLE`, `MIN_COST` hợp lệ và `PROJECT_MONTHS`. Xác nhận request D3 không đổi. `verify(inputs, times(1)).load(...)` và solver đúng 1 lần khi có ứng viên, 0 khi không có ứng viên. Không sử dụng phương án trả sai. |
| `PlannerControllerTest.java` | Cập nhật mock constructor hiện có. Dùng tổng 0 và MACC rỗng cho `OPTIMAL` rỗng. Kiểm `Cache-Control: no-store`, response có số âm, số 0 dạng number, không có khóa payback khi null. Với `INFEASIBLE` kiểm trống cả hai khóa bằng `doesNotHaveJsonPath()`. Với `OUT_OF_RANGE` kiểm còn totals D3. Thêm body có `macc` bị từ chối 400. Giữ đầy đủ test quyền 401, 403, OWNER và EDITOR. |
| `PlannerIT.java` | Dùng `PostgresIntegrationTestSupport`, `TestTenant` và migration thật. Giữ `@MockitoBean PlannerClient`, nêu rõ solver giả trong ca này. Dựng kỳ, kiểm kê và D2 như ca 100 triệu. Stub lựa chọn theo thứ tự LED 100, mặt trời 2, VFD 3. Đối chiếu cost, tuổi thọ, hoàn vốn với bảng 6.2 và với D1 bằng mã. Kiểm cả kỳ đã khóa, khác tổ chức hoặc xưởng trả 404. Đọc lại cấu hình D2 và tổng kiểm kê trước/sau phải như nhau. |
| Hồi quy | Chạy `PlannerClientTest`, `AbatementOptionIT`, `OptimizerConstraintIT`, bộ test solver Python và toàn bộ `verify`. Giữ xử lý 502/503/504, không trả phản hồi thành công nếu D3 lỗi. Không hạ điều kiện của test cũ. |

## 8. Hợp đồng bàn giao cho Vanh

### 8.1. Hàm đọc dữ liệu

Tạo `frontend/src/pages/optimizer/planMacc.ts` chỉ import type qua đường dẫn tương đối `../../types/planner` để có thể import thuận tiện từ cả ứng dụng và Playwright. Xuất đúng các kiểu và hàm này, không thêm React hook.

```typescript
export type MaccRow = MaccBar & PlanItem;

export type PlanMaccView =
  | { kind: "ready"; rows: MaccRow[]; totalReductionTonnes: number }
  | { kind: "empty" | "infeasible" | "unavailable" | "out-of-range" | "invalid" };

export function readPlanMacc(plan: PlanResponse): PlanMaccView
```

Dòng cuối là chữ ký, agent viết thân hàm theo các bước sau. Hàm nhận kết quả D3 đã qua kiểm tra cơ bản của `useBudgetPlan`. Không gọi mạng, không tự suy ra chỉ số bị thiếu từ tổng hoặc từ API khác.

1. Nếu `plan.status === "INFEASIBLE"`, trả `infeasible` khi `macc` và `totals` vắng/null cùng `items=[]`. Nếu có dữ liệu mâu thuẫn trả `invalid`. Với hai trạng thái có nghiệm, `macc == null` trả `unavailable` để hỗ trợ backend cũ.
2. Nếu có `macc`, kiểm là object, có mảng `bars`, có `totals` và `totals.annualReductionKg` hữu hạn, không âm. `OUT_OF_RANGE` cần `bars=[]`, không có tổng D4 và có ít nhất một item, trả `out-of-range`. Trạng thái khác ngoài `READY` hay cấu trúc sai trả `invalid`.
3. Với `READY`, `totalReductionTonnes` phải là number hữu hạn không âm và khớp `totals.annualReductionKg / 1000`. Đếm số cột bằng số item. Khi cả hai mảng rỗng, hai tổng giảm phải bằng 0 chính xác, trả `empty`. Trường hợp có dòng, cả hai tổng phải dương.
4. Tạo `Map` từ `plan.items` theo `code`, từ chối mã trống, mã trùng hoặc dòng có lượng giảm không hữu hạn hoặc không dương. Mỗi cột phải có mã trong Map chưa dùng, tuổi thọ nguyên dương, giá là `Number.isSafeInteger` có dấu, payback nếu có là số hữu hạn ≥ 0. Kiểm `annualSavingVnd` là số hữu hạn, dương thì phải có payback, ngược lại payback phải vắng/null. Kiểm bằng `!= null` để giữ năm 0. Không tự ép chuỗi thành số.
5. Kiểm tọa độ và chiều rộng là số hữu hạn. Rộng dương, đầu tiên xuất phát đúng 0, mỗi đầu kế tiếp khớp cuối trước đó, mọi đầu ≥ 0 và cuối > đầu. Kiểm `end ≈ start + width`, `width ≈ item.annualReductionKg / 1000`, điểm cuối cùng khớp tổng D4. Kiểm giá tăng dần, nếu bằng nhau thì `code` tăng nghiêm theo toán tử so sánh chuỗi JavaScript với mã ASCII. Không tự sửa thứ tự sai. Dùng `Math.abs(a - b) <= 8 * Number.EPSILON * Math.max(1, Math.abs(a), Math.abs(b))` cho các so sánh gần bằng. Không dùng sai số để so mã, số lô, giá hay phân loại dấu.
6. Nếu bất kỳ điều kiện nào sai, trả `{kind:"invalid"}`, không làm hỏng phần D3, không trả tập con hoặc ném lỗi vì một cột null. Nếu đạt, tạo `rows` theo thứ tự `macc.bars` với các trường cột và thông tin `PlanItem` đã ghép. Chỉ lấy trường MACC đã khai báo, không cho thuộc tính dư ghi đè tên, nguồn hoặc số liệu D3. Giữ nguyên đối tượng gốc, kể cả mảng, không dùng `items.sort`. Trả `kind:"ready"` với `rows` và `totalReductionTonnes` từ server.

### 8.2. Cách dùng khi Vanh làm biểu đồ sau này

Trong `BudgetResult({data})` của `BudgetSimulator.tsx`, Vanh sẽ gọi `const view = readPlanMacc(data)`. Không chỉnh JSX trong phần việc của Hoàng. Khi `ready`, xem `view.rows` như bảng vẽ đã sắp sẵn.

| Thành phần | Giá trị bàn giao |
|---|---|
| Trục X | “Mức giảm tích lũy (t CO₂e/năm)” · “Cumulative reduction (t CO₂e/year)”. Miền `[0, view.totalReductionTonnes]`. Hai cạnh của cột là `startTonnes` và `endTonnes`. |
| Trục Y | “Chi phí giảm phát thải (VND/t CO₂e)” · “Abatement cost (VND/t CO₂e)”. Vẽ từ 0 tới `costPerTonneCo2eVnd`, giữ cả phần âm. Miền gồm 0 và mọi giá trị. Nếu toàn bộ bằng 0 dùng miền [-1,1] và vẫn liệt kê số liệu trong bảng. |
| Nhãn | `nameVi` hoặc `nameEn` theo ngôn ngữ. `unit` theo D3, giữ cách hiện `lots × units/lots kW` cho VFD. Đọc `source`, `assumptions` và `assumption` từ hàng đã ghép. Không dịch hoặc sửa chuỗi nguồn gốc. |
| Chi tiết | Số lượng, vốn VND, tiết kiệm VND/năm, tuổi thọ, tấn/năm, VND/tấn, số năm hoàn vốn. Dùng định dạng số theo locale. Hiện tiền/tấn 0 chữ số lẻ, năm tối đa 2, tấn tối đa 9 trong chi tiết. Nếu payback vắng, diễn đạt “Không hoàn vốn từ khoản tiết kiệm hằng năm”. Giá trị 0 hiển thị 0. |
| Trạng thái | `empty` là chưa chọn giải pháp. `infeasible` là chưa có tổ hợp thỏa mục tiêu. `unavailable` là backend cũ thiếu dữ liệu. `out-of-range` là vượt phạm vi hiển thị. `invalid` là dữ liệu bất nhất. Chỉ vẽ khi `ready`. Giữ cảnh báo D3 về giả định, cơ sở quy năm, chỉ xét thiết bị và nghiệm khả thi. |

Khi đổi ngân sách, kỳ, xưởng, dữ liệu thiết bị hoặc phiên đăng nhập, dùng kết quả hiện hành duy nhất của `useBudgetPlan`. Khi đang chờ hoặc lỗi, không giữ đường cũ. Đổi VI/EN chỉ đổi nhãn. Không tạo `localStorage`, query key, lần debounce hoặc request mới cho MACC. Không dùng giá trị tấn đã làm tròn trên giao diện D3 làm điểm cuối của cột.

## 9. Kiểm thử TypeScript và nghiệm thu xuyên suốt

### 9.1. Vitest

- `plan-macc.test.ts` dùng mẫu 100 triệu mục 4.2 với `items` theo thứ tự mã D3. Kiểm tên song ngữ, đơn vị, số lô, nguồn, dấu âm, hai loại hoàn vốn, mốc cuối và tính bất biến của input. Đóng băng cả hai mảng, thử phần tử có thuộc tính dư trùng tên thuộc tính D3.
- Dùng `it.each` kiểm đủ 6 trạng thái của hàm đọc. Gồm phản hồi D3 cũ, `macc:null`, có nghiệm rỗng, không có nghiệm, vượt phạm vi, cột null, mã thiếu/thừa/trùng, giá trị dạng chuỗi, giá không nguyên, số vô hạn, `NaN`, payback 0 và vắng, đảo thứ tự, trùng chi phí, khoảng hở/chồng lấn, tổng sai, cột siêu nhỏ. Cần có một ca số thập phân như 0,1 + 0,2 để chứng minh dung sai hoạt động.
- `budget-races.test.tsx` mở rộng ca A → B → A có sẵn với hai payload MACC thực sự khác nhau. Dùng mốc 300.000 có 1 LED và 0 có nghiệm rỗng. Khi quay lại cùng ngân sách 300.000, sửa số đèn về 0 để trạng thái đúng là rỗng. Phản hồi của A lần đầu tới trễ không được xuất hiện. Đổi kỳ/phiên trong lúc chờ vẫn hủy như D3. Không thay bộ hẹn giờ 300 ms hoặc timeout 6 giây.

### 9.2. Playwright trên máy thử

Mở rộng đúng test `solves the budget plan through PostgreSQL, Spring and FastAPI in Chromium` trong `frontend/e2e/optimizer-budget.spec.ts`. Dùng `D3_LIVE=1`, không thêm cờ D4. Dùng lại thao tác đăng ký, tạo xưởng, kỳ và cấu hình D2 của test. Không lưu mật khẩu hay token trong fixture, ảnh hoặc báo cáo.

1. Khi test đã gọi `GET /optimizer/options`, lưu các chỉ số theo `code` để đối chiếu độc lập. Chỉ test được dùng GET này. Không thêm GET vào mã ứng dụng. Đảm bảo danh mục đáp ứng mục 6.2 trước khi so số.
2. Với `maximum` kiểm chính xác JSON MACC mục 4.2, gồm từng cột, thứ tự, tổng và cả `targetMet=false`. Với `minimum` kiểm `MIN_COST`, mục tiêu D2 10%, bỏ trần ngân sách, vốn 119 triệu, giảm 24,748 tấn, 4 kWp. Với `impossible` cùng mục tiêu và trần 100 triệu, không có `totals` và `macc`.
3. Trong vòng lặp 14 mốc, kiểm trực tiếp `data.macc` của **response thật từ trình duyệt**. Tính các độ rộng kỳ vọng độc lập bằng số nguyên micro-kg từ fixture D3. Lần lượt lấy `motors × 4_949_600_000`, `led × 66_819_600`, `solarKwp × 804_310_000`. Bỏ phần bằng 0, cộng số nguyên trước rồi chia `1_000_000_000` để so với các mốc. Không lấy cùng hàm sản phẩm để sinh đáp án. So giá, tuổi thọ và payback với mục 6.2. Kiểm cả thứ tự và tập mã của `items` còn nguyên. Gọi thêm `readPlanMacc(data)` trong test để kiểm dữ liệu bàn giao.
4. Ở 100 triệu, đặt mái về 0, đợi đúng POST có `roofAreaM2=0`. VFD và LED còn 21,53076 tấn, tiền dư 19 triệu, không còn mã mặt trời. Khôi phục mái 60, có lại ba cột. Đăng ký `waitForResponse` trước thao tác, lọc cả URL, phương thức và trường thay đổi trong body để tránh bắt nhầm request.
5. Kiểm màn hình desktop 1366×768 ở mốc 100 triệu trả đúng `23,14 tấn CO₂e/năm`, mobile 375×812 ở 200 triệu có `29,57 tấn CO₂e/năm`. Kiểm phản hồi POST của mốc 200 triệu có tổng 29,57386, không chỉ đọc nhãn làm tròn. Giữ thử kéo slider, bàn phím, đổi tiếng, mạng chậm và modal cũ. Không buộc test thấy biểu đồ chưa thuộc phần Hoàng.
6. Sau khi chỉnh xong thiết bị và có kết quả ổn định, với một lần đổi ngân sách riêng biệt kiểm đúng một POST kế hoạch sau debounce. Không có request MACC riêng, không có PUT phát sinh từ mô phỏng và cấu hình D2, tổng kiểm kê trước/sau giữ nguyên. Lưu ảnh D3 và JSON riêng của `macc` mốc 100, 200 triệu bằng `testInfo.outputPath` hoặc `test.info().outputPath`. Chỉ lưu dữ liệu thử, không ghi headers, token, storage state hoặc request đăng ký.

## 10. Lệnh chạy và kiểm tra bằng tay

Chạy PowerShell trên Windows. Không chạy các khối này với CMD. Dùng Java 21, Node 22, Python 3.11 theo CI hoặc môi trường tương thích đã có của dự án. Dùng Docker Desktop với Linux containers cho Testcontainers và PostgreSQL 16. Lệnh `npm.cmd`, `npx.cmd` dùng đúng bản Windows. Không cần khóa Gemini. Mỗi lệnh công cụ phải kiểm tra `$LASTEXITCODE`. Khi lỗi, đọc lỗi đầu tiên, sửa và chạy lại nhóm bị ảnh hưởng trước khi chuyển bước.

### 10.1. Kiểm thử không cần ba dịch vụ đang chạy

```powershell
Set-Location C:\AI\ecoTraceGlobal
git status --short --branch
java -version
node --version
docker info --format '{{.ServerVersion}}'

Push-Location ai-service
if (-not (Test-Path .\.venv\Scripts\python.exe)) {
    py -3.11 -m venv .venv
    .\.venv\Scripts\python.exe -m pip install -r requirements.txt
}
$env:MOCK_MODE = "true"
$env:DATABASE_URL = "sqlite:///" + (Join-Path $env:TEMP ("eco-d4-test-" + [guid]::NewGuid().ToString("N") + ".db")).Replace("\", "/")
.\.venv\Scripts\python.exe -m pip check
.\.venv\Scripts\python.exe -B -m pytest -p no:cacheprovider -q tests/test_planner.py tests/test_planner_api.py tests/test_contract.py
.\.venv\Scripts\python.exe -B -m pytest -p no:cacheprovider -q tests
Pop-Location

Push-Location backend
.\mvnw.cmd "-Dtest=PlanMaccTest,Planner*Test" test
.\mvnw.cmd "-Dit.test=PlannerIT,AbatementOptionIT,OptimizerConstraintIT" verify
.\mvnw.cmd verify
Pop-Location

Push-Location frontend
if (-not (Test-Path .\node_modules\.bin\vitest.cmd)) { npm.cmd ci }
npm.cmd run lint
npm.cmd test -- src/test/plan-macc.test.ts src/test/budget-races.test.tsx src/test/budget-simulator.test.tsx src/test/budget-input.test.ts
npm.cmd test
npm.cmd run build
npx.cmd playwright install chromium
$env:D3_LIVE = "0"
npx.cmd playwright test e2e/optimizer-budget.spec.ts --project=chromium --workers=1 --grep "uses the budget slider"
Pop-Location
```

Nếu thiếu thư viện Python, cài `requirements.txt` vào môi trường ảo dành cho dự án.
Nếu môi trường dùng chung có xung đột, tạo môi trường thử tách biệt. Nếu Maven Wrapper không tải được gói, kiểm tra kết nối và thử Maven đã cài tương thích JDK 21 với cùng tham số. Ghi rõ lệnh đã dùng. Không sửa CI, hạ yêu cầu kiểm thử hoặc xóa dữ liệu máy để xử lý lỗi môi trường. `PostgresIntegrationTestSupport` có thể bỏ qua test nếu thiếu Docker. Kiểm số thực chạy trong `backend/target/surefire-reports` và `backend/target/failsafe-reports`, không dựa riêng vào dòng BUILD SUCCESS.

### 10.2. Chạy hệ thống cách ly

Mở bốn cửa sổ PowerShell. Kiểm tra trước bằng `Get-NetTCPConnection -State Listen -LocalPort 55438,8001,8080,5173 -ErrorAction SilentlyContinue`. Các cổng phải trống cho lượt thử tách biệt. Không dừng ứng dụng đang được người dùng sử dụng, không kết nối database phát triển để tạo mẫu. Nếu cổng đã bận, dùng môi trường thử riêng với cùng cổng nội bộ. Không đổi proxy hay CORS của dự án chỉ để chạy thử.

**A · FastAPI và OR-Tools**

```powershell
Set-Location C:\AI\ecoTraceGlobal\ai-service
$env:MOCK_MODE = "true"
$env:DATABASE_URL = "sqlite:///" + (Join-Path $env:TEMP ("eco-d4-api-" + [guid]::NewGuid().ToString("N") + ".db")).Replace("\", "/")
.\.venv\Scripts\python.exe -B -m uvicorn app.main:app --host 127.0.0.1 --port 8001
```

**B · PostgreSQL tạm và Spring**. Dùng thư mục riêng cho tệp cục bộ, không in thông tin xác thực. Giữ cửa sổ B để dừng đúng container.

```powershell
Set-Location C:\AI\ecoTraceGlobal\backend
$d4Temp = Join-Path $env:TEMP ("eco-d4-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $d4Temp | Out-Null
$env:STORAGE_TYPE = "local"
$env:STORAGE_LOCAL_DIR = Join-Path $d4Temp "uploads"
$env:PASSPORT_SIGNER = "local"
$env:PASSPORT_SIGNING_KEY_PATH = Join-Path $d4Temp "signing-key.txt"
$env:ACCOUNT_MAIL_ENABLED = "false"
$env:JWT_SECRET = [guid]::NewGuid().ToString("N") + [guid]::NewGuid().ToString("N")
$env:DB_USER = "ecotrace_d4"
$env:DB_PASSWORD = [guid]::NewGuid().ToString("N")
$env:DB_URL = "jdbc:postgresql://127.0.0.1:55438/ecotrace_d4"
$env:POSTGRES_PASSWORD = $env:DB_PASSWORD
$env:AI_SERVICE_URL = "http://127.0.0.1:8001"
$env:SERVER_ADDRESS = "127.0.0.1"
$env:SERVER_PORT = "8080"
$env:SPRING_PROFILES_ACTIVE = "dev"
$d4Container = docker run --rm -d -p 127.0.0.1:55438:5432 -e POSTGRES_DB=ecotrace_d4 -e POSTGRES_USER=ecotrace_d4 -e POSTGRES_PASSWORD postgres:16-alpine
if ($LASTEXITCODE -ne 0 -or -not $d4Container) { throw "Không tạo được PostgreSQL thử" }
$ready = $false
for ($i = 0; $i -lt 60; $i++) {
    docker exec $d4Container pg_isready -h 127.0.0.1 -U ecotrace_d4 -d ecotrace_d4
    if ($LASTEXITCODE -eq 0) { $ready = $true; break }
    Start-Sleep -Seconds 1
}
if (-not $ready) { throw "PostgreSQL thử chưa sẵn sàng" }
.\mvnw.cmd spring-boot:run
```

**C · Vite**. Vite đã chuyển tiếp `/api` đến vị trí Spring tương ứng.

```powershell
Set-Location C:\AI\ecoTraceGlobal\frontend
$env:VITE_API_BASE_URL = "/api/v1"
npm.cmd run dev -- --host localhost --port 5173 --strictPort
```

**D · Kiểm tra kết nối và trình duyệt**. Đợi Java khởi động xong với Flyway trên database thử. Đọc nhật ký xác nhận đúng cổng 55438 trước khi tạo tổ chức.

```powershell
Set-Location C:\AI\ecoTraceGlobal
Invoke-RestMethod http://127.0.0.1:8001/health | Select-Object status,mock_mode
$body = Get-Content -Raw -Encoding UTF8 .\ai-service\tests\fixtures\d3\solve-request.json
Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8001/ai/plan -ContentType "application/json" -Body $body | ConvertTo-Json -Depth 8
Push-Location frontend
$env:E2E_BASE_URL = "http://localhost:5173"
$env:D3_LIVE = "1"
$evidence = Join-Path $env:TEMP ("eco-d4-browser-" + [guid]::NewGuid().ToString("N"))
npx.cmd playwright test e2e/optimizer-budget.spec.ts --project=chromium --workers=1 --output $evidence
Pop-Location
git diff --check
git status --short --untracked-files=all
```

Khớp kết quả trực tiếp của Python với [solve-response.json](../ai-service/tests/fixtures/d3/solve-response.json). `/ai/plan` chỉ có trạng thái và lựa chọn. Kiểm tra `macc` tại Spring qua request trình duyệt ở mục sau. `MOCK_MODE=true` vô hiệu hóa các chức năng Gemini trong thử nghiệm này. OR-Tools vẫn giải bài toán D3 thật. D4 là phép tính xác định, không có bước Gemini cần bật.

### 10.3. Hoàng tự kiểm tra khi chưa có biểu đồ

**Cách nhanh nhất** là dùng Playwright Inspector trên cùng hệ thống thử. Chạy ở cửa sổ D sau khi bộ Playwright tự động đã chạy thành công.

```powershell
Set-Location C:\AI\ecoTraceGlobal\frontend
$env:E2E_BASE_URL = "http://localhost:5173"
$env:D3_LIVE = "1"
npx.cmd playwright test e2e/optimizer-budget.spec.ts --project=chromium --workers=1 --grep "solves the budget plan" --debug
```

1. Inspector dừng trước các thao tác trình duyệt. Dùng **Step over** đến khi đã mở `/optimizer`, ô số đèn là 100, số động cơ là 3, công suất là 10 và ngân sách là 100. Tổ chức, xưởng, kỳ, phiên đăng nhập và dữ liệu được test tạo tự động. Để test ở trạng thái tạm dừng. Nếu dùng tài khoản thử đã có đúng dữ liệu mục 6.3, mở [Tối ưu](http://localhost:5173/optimizer), chọn xưởng và kỳ năm 2026 tương ứng rồi thao tác như các bước tiếp.
2. Mở **F12 → Network → Fetch/XHR**, lọc `optimizer/plan`. Trong phần mô phỏng ngân sách, chọn **Theo kiểm kê năm**, mái 60, đèn 100, động cơ 3, mỗi động cơ 10 kW, lò 0. Chỉnh **Ngân sách thử (triệu đồng)** sang 50 rồi 100. Dừng nhập ít nhất 300 ms và chờ POST mới hoàn tất sau mỗi thay đổi. Không bấm lưu ràng buộc D2.
3. Chọn POST trả 200 của lần nhập cuối, xem **Payload** có `budgetVnd=100000000` rồi mở **Preview → macc → bars**. So với mục 4.2. Mở thêm `items` để kiểm mã, tên và dấu giả định. Trên màn hình D3 tổng được làm tròn thành 23,14 tấn, trong JSON vẫn là 23,13938.
4. Đổi ngân sách sang 0 để thấy mảng rỗng. Đổi sang 200 để thấy tổng 29,57386. Nhập lại 100 và đặt mái 0 để kiểm tra cột mặt trời biến mất. Khôi phục mái 60 và ngân sách 100. Phần thử tay có thể thay đổi số request của test, chỉ lấy kết quả tự động từ lượt riêng không có thao tác tay. Không chụp tab Headers hay thông tin phiên.
5. Ghi lại các ảnh mẫu cần thiết. Kết thúc lượt debug, dùng Ctrl+C ở các cửa sổ A, B, C đã khởi chạy. Chạy `docker stop $d4Container` trong đúng cửa sổ B sau khi Spring dừng. Chỉ dừng container tạm do chính lệnh trên tạo. Không dọn volume khác. Đóng các cửa sổ thử để bỏ biến môi trường phiên.

## 11. Điều kiện nghiệm thu và báo cáo

Agent triển khai tạo `docs/d4-kiem-thu.md` bằng tiếng Việt. Đầu báo cáo ghi ngày, commit nền, môi trường, phiên bản Java/Python/Node/PostgreSQL, migration dữ liệu và danh sách file thực tế. Tách các dòng sau để người đọc phân biệt rõ nguồn bằng chứng.

| Bằng chứng | Cần ghi |
|---|---|
| Unit, MockMvc, Vitest và Playwright mock | Tên lệnh, số đạt/lỗi/bỏ qua và phần mô phỏng cụ thể. |
| PostgreSQL qua Testcontainers | Số IT thực chạy, chỉ số D1 so với D4, quyền/kỳ khóa, phần `PlannerClient` được giả lập. |
| Chromium chạy xuyên suốt | Dữ liệu giả định V15, Spring + PostgreSQL + FastAPI + OR-Tools thật, số POST, mã phản hồi, các trường và đơn vị. Không ghi bí mật. |
| Bảng kết quả | Đủ 14 ngân sách với thứ tự cột, độ rộng, tổng tấn kỳ vọng, thực tế, chênh lệch và đạt/trượt. Thêm hai ca `MIN_COST`, mái 0, hoàn vốn không xác định và ca giá dương. Ghi rõ ca nào chỉ chạy bằng unit test. |
| Bàn giao Vanh | JSON `macc` thực từ 100 triệu, cách gọi `readPlanMacc`, bảng tên và đơn vị, đường dẫn minh chứng cục bộ, các trường hợp không vẽ, giới hạn giả định. |
| Tồn tại | Lỗi, phần chưa xác minh, test bị bỏ qua và lý do cụ thể. Ghi rõ chưa có biểu đồ của Vanh và không có yêu cầu gọi Gemini cho D4. |

**Danh sách kiểm cuối**

- [ ] Kết quả D3 với cùng đầu vào giữ nguyên mọi trường cũ và thứ tự `items`. Không đổi hợp đồng Python, không tăng lượt giải hay truy vấn dữ liệu trong luồng sản phẩm.
- [ ] Đáp án A và cả bốn mã V11/V15 đều đạt. Các cột có đủ nguồn khi ghép theo mã, thứ tự chi phí rồi mã, liền nhau, không cộng trùng, tổng bằng `totals.annualReductionKg / 1000`.
- [ ] `OPTIMAL`, `FEASIBLE`, `INFEASIBLE`, có nghiệm rỗng, target chưa đạt, đầu vào sai, thiếu dữ liệu, vượt phạm vi, 0/âm và số lẻ được kiểm như tài liệu.
- [ ] Kiểm thử Java, Python, TypeScript, lint/build, PostgreSQL và trình duyệt đã chạy. Phân biệt test qua mô phỏng, test đã chạy thật và test bị bỏ qua. Không khẳng định đạt toàn bộ nếu còn bước bị chặn.
- [ ] Kiểm `git diff --check`, `git diff --stat`, `git status --short --untracked-files=all` và đọc cả file mới. Không đưa cache, test-results, target, dist, DB, khóa, token, tệp môi trường hoặc ảnh chứa dữ liệu thật vào Git. Giữ mã test và fixture giả.
- [ ] Báo cho Hoàng danh sách file, đầu ra 100 triệu, lệnh chạy lại, cách kiểm tra Network, phần giao Vanh và phần chưa xác minh. Không tự commit/push, không chuyển sang D6.

## 12. Lệnh giao việc cho agent

> Đọc toàn bộ `docs/huong-dan-agent-d4-tinh-chi-phi-giam-phat-thai-macc.md` và các file nguồn được chỉ ra. Chỉ triển khai phần D4 của Hoàng theo hợp đồng trong tài liệu. Tái sử dụng D1 và kết quả D3, không thay bộ giải, không làm biểu đồ của Vanh hay D6. Viết test, chạy PostgreSQL thử, FastAPI, Spring, React và Chromium, đối chiếu 14 mốc và cả hai mục tiêu. Chủ động sửa lỗi trong phạm vi, bảo toàn thay đổi hiện có, lập báo cáo `docs/d4-kiem-thu.md`. Không tự commit hoặc push Git. Khi hoàn thành, báo file thay đổi, kết quả thực tế, phần chưa chạy được và cách kiểm tra bằng tay.
