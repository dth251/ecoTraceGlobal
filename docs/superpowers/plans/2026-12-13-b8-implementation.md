# B8 — Kiểm tra hồ sơ Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Hiển thị và truy vết kết quả đối chiếu theo kỳ qua API thật.

**Architecture:** Giữ backend reconciliation hiện có. Thêm API client, query theo phiên/kỳ và thẻ độc lập với tổng phát thải.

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

- Dashboard tổng bằng 0 vẫn phải hiện kiểm tra hồ sơ (Task 2).
- PASSED có skipped > 0 không được trình bày như kiểm tra đầy đủ (Task 2).
- Đổi kỳ/đăng xuất trong lúc request chạy không hiện dữ liệu cũ (Task 1–2).
- VIEWER mở chứng từ để xem được, không cần quyền nhập liệu (Task 2).
- Kiểm tra lại thất bại không biến kết quả cũ thành kết quả mới (Task 2).

## Cách chạy kiểm thử

Frontend: chạy từ `frontend`; backend: từ `backend`. Windows dùng `.\mvnw.cmd`. Integration test phải chạy trên PostgreSQL thật bằng Testcontainers hoặc cấu hình kiểm thử DB riêng hiện có. Kiểm tra số test thực chạy: skipped vì thiếu Docker không được tính là nghiệm thu đạt.

Các test mới bên dưới phải chạy và thất bại vì thiếu hành vi trước khi viết implementation. Kết thúc mỗi task bằng commit chỉ các path thuộc task, không dùng `git add .`.

### Task 1: API và query có ngữ cảnh

**Files:**
- Create: `frontend/src/api/reconciliation.ts`
- Create: `frontend/src/queries/useReconciliation.ts`
- Modify: `frontend/src/types/domain.ts`, `frontend/src/queries/keys.ts`
- Test: `frontend/src/test/reconciliation-query.test.tsx`

**Interfaces:** Produces `CheckStatus = 'PASSED' | 'WARNING' | 'FAILED' | 'SKIPPED'`, `ReconciliationReport`/`CheckResult` khớp Java records; `reconciliationApi.report(periodId: string): Promise<ReconciliationReport>`; `useReconciliation(periodId: string | null)` trả UseQueryResult. Key `keys.reconciliation(session: string, periodId: string)` dùng sessionVersion + user/org như B1.

- [x] **Step 1: Write failing tests.** `doesNotFetchWithoutPeriod`: assert requestCount === 0; `isolatesPeriodAndSession`: resolve A sau B, assert current.data.periodId === B; `preservesZeroAndNull`: assert actual === 0 và expected === null. Dùng MSW và renderHook/QueryClientProvider theo test B1.
- [x] **Step 2: Verify failure.** Run `npm test -- src/test/reconciliation-query.test.tsx`; expect failed assertions/missing implementation, not an environment error.
- [x] **Step 3: Implement.** GET `/reconciliation?periodId=...`; disabled khi chưa có kỳ/phiên. Không giữ previousData xuyên kỳ/phiên. Định nghĩa rõ mọi trường từ ReconciliationReport.java và CheckResult.java; details là Record<string, unknown>, không cast thành kết luận AI.
- [x] **Step 4: Verify pass.** Run the same command; expect all named tests PASS, no skipped integration scenarios.
- [x] **Step 5: Commit.** Stage only this task's listed files and commit `feat(frontend): B8 API và query đối chiếu theo phiên`.

### Task 2: Thẻ, truy vết và làm mới sau sửa dữ liệu

**Files:**
- Create: `frontend/src/pages/dashboard/ReconciliationCard.tsx`
- Modify: `frontend/src/pages/dashboard/DashboardPage.tsx`, `frontend/src/pages/documents/DocumentsPage.tsx`, `frontend/src/pages/activities/ActivitiesPage.tsx`
- Modify: `frontend/src/queries/useDocumentEntry.ts`, `frontend/src/queries/useImports.ts`, `frontend/src/queries/useIndustryProfile.ts`
- Modify: `frontend/src/i18n/vi.json`, `frontend/src/i18n/en.json`
- Test: `frontend/src/test/reconciliation-card.test.tsx`

**Interfaces:** Consumes Task 1; produces `ReconciliationCard({periodId}: {periodId: string})`. Liên kết `/documents?documentId=...` và `/activities?activityId=...` được trang đích chọn trong dữ liệu tenant/kỳ hiện tại; không gọi route entry chỉ cho editor.

- [x] **Step 1: Write failing tests.** `visibleWithZeroEmissions`: assert heading Kiểm tra hồ sơ present khi totalKg === 0; `passedWithSkippedShowsIncomplete`: assert PASSED + skipped=1 hiện nhắc chưa đủ; `failedRefreshKeepsOldTimestamp`: assert checkedAt cũ và nhãn lỗi; `viewerCanInspectDocument`: assert xem chi tiết mở đúng documentId không có nút sửa; `invalidSelectionDoesNotExposeDocument`: assert ID khác tenant không hiện dữ liệu. Test 4 status, null/0, đổi kỳ và VI/EN.
- [x] **Step 2: Verify failure.** Run `npm test -- src/test/reconciliation-card.test.tsx src/test/reconciliation-query.test.tsx`; expect failed assertions/missing implementation, not an environment error.
- [x] **Step 3: Implement.** Render card ở mọi nhánh dashboard có periodId, kể cả summary lỗi/empty; lỗi reconciliation không làm mất summary. Hiện timestamp, counters, server messages, expected/actual/unit, norms nguồn và links; code lạ hiển thị an toàn. Dùng organizationApi.effectiveNorms hiện có. Invalidate prefix reconciliation sau lưu entry, import thành công, activity CRUD, đổi industry và tính lại emissions; rà mutation nằm trong page để gắn invalidation tương ứng. Retry giữ nhãn kết quả cũ nếu có. Refetch khi quay lại dashboard hỗ trợ cập nhật ngoài tab.
- [x] **Step 4: Verify pass.** Run the same command; expect all named tests PASS, no skipped integration scenarios.
- [x] **Step 5: Commit.** Stage only this task's listed files and commit `feat(frontend): B8 thẻ kiểm tra hồ sơ và truy vết`.

## Nghiệm thu B8

- [x] Run `npm run lint`, `npm run build` và toàn bộ test frontend sau khi các test tập trung đạt.
- [x] Browser desktop/mobile với backend thật: kỳ có lỗi, kỳ rỗng, đổi kỳ, mở chứng từ, retry khi AI/backend lỗi. Kiểm tra VIEWER/EDITOR và tenant riêng.
- [x] Lưu bằng chứng tại `docs/superpowers/verification/2026-12-13-b8.md`; ghi rõ B5/B7 chưa hoàn tất nếu bị SKIPPED. Không tuyên bố canIssue từ thẻ.


Đã triển khai và kiểm chứng ngày 13/12/2026 trên nhánh `codex/b8-d2-k4-k6`; xem `docs/superpowers/verification/2026-12-13-b8.md` và ledger cho các điều chỉnh nhỏ khi thực thi. Đã review độc lập và sửa các phát hiện bằng test hồi quy; xem `docs/superpowers/verification/2026-12-13-native-final-review.md`.
