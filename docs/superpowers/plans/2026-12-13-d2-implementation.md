# D2 — Ràng buộc cơ sở Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Lưu và tải ràng buộc cho đúng cơ sở trên trang Optimizer.

**Architecture:** Dùng nguyên API constraint backend. Tách bộ chuyển đổi decimal, query theo phiên/cơ sở và form riêng.

**Tech Stack:** React 18, TypeScript, React Query 5, Vitest, Spring Boot, PostgreSQL, JUnit.

**Spec:** [Thiết kế đã duyệt](../specs/2026-12-13-b8-d2-k4-k6-design.md). Read both documents before implementation.

## Global Constraints

- Nghiệm thu bằng dữ liệu giả lập ngày 19/12/2026; chưa phải nghiệm thu vận hành doanh nghiệp.
- Chữ mới có cả tiếng Việt và tiếng Anh.
- Backend quyết định quyền; frontend dùng tập vai trò chính xác.
- Cache và draft gắn với phiên đăng nhập, doanh nghiệp, kỳ hoặc cơ sở tương ứng.
- Không sửa migration đã chạy; xác định số tiếp theo từ checkout lúc triển khai (backlog hiện ghi V15).
- Không đưa thay đổi có sẵn trong `.env.example` và `docker-compose.yml` vào commit task.
- Khi thực thi tạo checkout/nhánh `codex/` riêng theo quy trình worktree; không triển khai code trực tiếp trên main.

## Review Focus

- Rỗng khác 0, ngân sách lớn không mất chữ số qua JSON (Task 1).
- Phần trăm và năm phải cùng có hoặc cùng rỗng (Task 1–2).
- Đổi cơ sở khi có draft không mất thay đổi âm thầm (Task 2).
- SYSTEM_ADMIN không được hiện nút ghi chỉ vì hook thứ bậc (Task 2).
- Kỳ khóa không ngăn sửa dữ liệu cấp cơ sở (Task 2).

## Cách chạy kiểm thử

Frontend: chạy từ `frontend`; backend: từ `backend`. Windows dùng `.\mvnw.cmd`. Integration test phải chạy trên PostgreSQL thật bằng Testcontainers hoặc cấu hình kiểm thử DB riêng hiện có. Kiểm tra số test thực chạy: skipped vì thiếu Docker không được tính là nghiệm thu đạt.

Các test mới bên dưới phải chạy và thất bại vì thiếu hành vi trước khi viết implementation. Kết thúc mỗi task bằng commit chỉ các path thuộc task, không dùng `git add .`.

### Task 1: Hợp đồng decimal và API constraint

**Files:**
- Create: `frontend/src/lib/optimizerConstraints.ts`
- Modify: `frontend/src/api/optimizer.ts`, `frontend/src/types/domain.ts`, `frontend/src/queries/keys.ts`
- Create: `frontend/src/queries/useOptimizerConstraints.ts`
- Test: `frontend/src/test/optimizer-constraints.test.ts`

**Interfaces:** Produces `OptimizerConstraint` với facilityId:string, roofAreaM2/budgetVnd/targetReductionPct:string|null, targetYear:number|null, note:string|null; `buildConstraintRequest(draft: ConstraintDraft): UpdateOptimizerConstraintRequest`; `optimizerApi.constraints(facilityId)` và `updateConstraints(facilityId, body)`; `useOptimizerConstraints(facilityId: string|null)` với session key.

- [x] **Step 1: Write failing tests.** `emptyIsNullZeroIsZero`: assert budgetVnd null cho ''; '0' cho '0'; `preservesDecimalResponse`: response 9007199254740993.25 thành chuỗi y hệt; `validatesTargetPair`: pct='20', year='' throws; `bounds`: -1 roof/budget throws, pct=0/100.01 throws, pct=100 passes, years 2025/2100 pass, 2024/2101 fail, note 1001 chars throws.
- [x] **Step 2: Verify failure.** Run `npm test -- src/test/optimizer-constraints.test.ts`; expect failed assertions/missing implementation, not an environment error.
- [x] **Step 3: Implement.** GET/PUT đúng facility endpoint; parse decimal từ response text trước JSON rounding theo mẫu organizationApi. Gửi số decimal dưới dạng chuỗi JSON mà Jackson BigDecimal chấp nhận; targetYear vẫn integer. Không dùng Number() cho decimal; regex decimal không âm, không exponent, cho phép dấu chấm thập phân và hướng dẫn định dạng rõ. Empty -> null; trim ghi chú; PUT gửi đầy đủ mọi trường. Session-fence response/mutation theo B1.
- [x] **Step 4: Verify pass.** Run the same command; expect all named tests PASS, no skipped integration scenarios.
- [x] **Step 5: Commit.** Stage only this task's listed files and commit `feat(frontend): D2 API ràng buộc và decimal chính xác`.

### Task 2: Form ràng buộc trên Optimizer

**Files:**
- Create: `frontend/src/pages/optimizer/FacilityConstraintsForm.tsx`
- Modify: `frontend/src/pages/optimizer/OptimizerPage.tsx`, `frontend/src/i18n/vi.json`, `frontend/src/i18n/en.json`
- Test: `frontend/src/test/facility-constraints-form.test.tsx`
- Existing regression: `backend/src/test/java/com/ecotrace/optimizer/OptimizerConstraintIT.java`

**Interfaces:** Consumes Task 1 và useFacilities; produces `FacilityConstraintsForm()` bao gồm chọn cơ sở, form và xác nhận bỏ draft. Không có props periodId, không nối optimizer.generate với D3 giả.

- [x] **Step 1: Write failing tests.** `switchDirtyFacilityRequiresDiscard`: cancel giữ draft A; confirm đổi B; `lateResponseCannotOverwriteB`: A resolve muộn không đổi B; `saveReload`: PUT body rồi GET khớp; `roleMatrix`: OWNER/EDITOR ghi, VIEWER/SYSTEM_ADMIN chỉ đọc; `lockedPeriodStillEditable`: OWNER lưu khi kỳ khóa; `noFacilities`: hiện link settings; test lỗi save giữ draft và logout xóa draft.
- [x] **Step 2: Verify failure.** Run `npm test -- src/test/facility-constraints-form.test.tsx src/test/optimizer-constraints.test.ts`; expect failed assertions/missing implementation, not an environment error.
- [x] **Step 3: Implement.** Khối ràng buộc luôn hiện độc lập recommendations/period. Dùng fields/validation Task 1, nhãn VND/m²/% và 2025–2100. Disable đổi cơ sở và gửi lặp khi save; kiểm tra session sau await trước toast/reset/cache. Hiện thông báo lưu chưa có nghĩa gợi ý hiện tại đã dùng ràng buộc. Cơ sở không còn truy cập được: lỗi rõ, không tự chuyển rồi lưu sang cơ sở khác.
- [x] **Step 4: Verify pass.** Run the same command; expect all named tests PASS, no skipped integration scenarios.
- [x] **Step 5: Commit.** Stage only this task's listed files and commit `feat(frontend): D2 form ràng buộc theo cơ sở`.

## Nghiệm thu D2

- [x] Run `npm run lint`, `npm run build`, frontend tests và backend `.\mvnw.cmd "-Dit.test=OptimizerConstraintIT" verify` trên PostgreSQL thật.
- [x] Qua HTTP thật lưu/tải decimal lớn, null/0, cặp target/year; OWNER/EDITOR/VIEWER/SYSTEM_ADMIN và tenant khác. Xác nhận chuỗi decimal request được backend deserialize đúng.
- [x] Browser desktop/mobile; ghi `docs/superpowers/verification/2026-12-13-d2.md`. Giới hạn: chưa phát hiện ghi đè nhiều người, chưa có baseline/hợp đồng MILP D3.


Đã triển khai và kiểm chứng ngày 13/12/2026 trên nhánh `codex/b8-d2-k4-k6`; xem `docs/superpowers/verification/2026-12-13-d2.md` và ledger cho các điều chỉnh nhỏ khi thực thi. Đã review độc lập và sửa các phát hiện bằng test hồi quy; xem `docs/superpowers/verification/2026-12-13-native-final-review.md`.
