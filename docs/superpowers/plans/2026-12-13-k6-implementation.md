# K6 — Phiên bản và thu hồi hộ chiếu Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Quản lý chuỗi hộ chiếu bất biến, QR lịch sử và thu hồi có audit.

**Architecture:** Thêm metadata chuỗi, transaction issue/replace và payload schema v3. Một bộ resolver trạng thái dùng chung list/public/proof/readiness để không diễn giải khác nhau.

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

- Nhiều hộ chiếu legacy cùng tổ hợp có thứ tự xác định, không bị ký lại (Task 1).
- Cấp/thay thế đồng thời không sinh hai đầu hoặc nhánh (Task 2).
- Thu hồi bản mới nhất không làm bản trước sống lại (Task 1–3).
- Schema v3 phải giữ kiểm tra publicCode và proof lịch sử (Task 2–3).
- Lý do/actor nội bộ không lộ trong public API, audit lặp không nhân đôi (Task 2–3).

## Cách chạy kiểm thử

Frontend: chạy từ `frontend`; backend: từ `backend`. Windows dùng `.\mvnw.cmd`. Integration test phải chạy trên PostgreSQL thật bằng Testcontainers hoặc cấu hình kiểm thử DB riêng hiện có. Kiểm tra số test thực chạy: skipped vì thiếu Docker không được tính là nghiệm thu đạt.

Các test mới bên dưới phải chạy và thất bại vì thiếu hành vi trước khi viết implementation. Kết thúc mỗi task bằng commit chỉ các path thuộc task, không dùng `git add .`.

### Task 1: Metadata và resolver vòng đời

**Files:**
- Modify: `backend/src/main/java/com/ecotrace/passport/domain/Passport.java`, `backend/src/main/java/com/ecotrace/passport/PassportRepository.java`
- Create: `backend/src/main/java/com/ecotrace/passport/PassportLifecycleService.java`
- Create: `backend/src/main/resources/db/migration/V<N>__passport_versions.sql` (số mới sau các migration K4)
- Test: `backend/src/test/java/com/ecotrace/passport/PassportVersionMigrationIT.java`, `PassportLifecycleTest.java`

**Interfaces:** Produces `PassportLifecycleService.describe(Passport p): LifecycleView(status,versionNumber,previousPublicCode,replacementPublicCode,latestPublicCode)`; `status` enum VALID/SUPERSEDED/REVOKED. Entity thêm versionNumber int, previousPassportId UUID|null, revocationReason String|null, revokedBy UUID|null. Resolver không cập nhật payload.

- [x] **Step 1: Write failing tests.** `legacyOrderIsStable`: issuedAt hòa thì UUID ASC quyết định; versions [1,2,3]; `payloadUnchanged`: JSON/hash/signature/keyId/snapshot trước và sau migration bằng nhau; `noResurrection`: v2 revoked -> v1 SUPERSEDED, v2 REVOKED; `revokedOldStillLinksLatest`: REVOKED ưu tiên, latestPublicCode trỏ v3; `uniqueRootAndChild`: hai root hoặc hai child fail DB. Fixture migration phải tạo dữ liệu ở schema trước migration rồi migrate, không chỉ insert vào schema cuối.
- [x] **Step 2: Verify failure.** Run `.\mvnw.cmd "-Dtest=PassportLifecycleTest" "-Dit.test=PassportVersionMigrationIT" verify`; expect failed assertions/missing implementation, not an environment error.
- [x] **Step 3: Implement.** Backfill theo org/period/product, issuedAt ASC và UUID ASC; version từ 1, previous liên tiếp, không sửa revokedAt cũ; lý do/actor legacy null và UI gọi là thông tin chưa ghi nhận. Unique (org,period,product,versionNumber), unique previousPassportId khi nonnull, FK previous, CHECK root version1/nonroot version>1. Ghi báo cáo truy vấn dữ liệu legacy trước/sau ở docs/passport-versions.md. Resolver lấy hậu duệ trong cùng tenant/tổ hợp, không coi chữ ký sai là vòng đời REVOKED tự động.
- [x] **Step 4: Verify pass.** Run the same command; expect all named tests PASS, no skipped integration scenarios.
- [x] **Step 5: Commit.** Stage only this task's listed files and commit `feat(passport): K6 metadata phiên bản và trạng thái`.

### Task 2: Issue, replace, revoke và ký payload

**Files:**
- Modify: `backend/src/main/java/com/ecotrace/passport/PassportService.java`, `PassportController.java`, `SigningService.java`
- Modify: `backend/src/main/java/com/ecotrace/product/ProductRepository.java`, `backend/src/main/java/com/ecotrace/passport/PassportRepository.java`
- Create: `backend/src/main/java/com/ecotrace/passport/PassportIssuanceService.java` (tách xây payload/ký/snapshot dùng chung issue/replace)
- Test: `backend/src/test/java/com/ecotrace/passport/PassportVersionIssuanceIT.java`, `PassportRevocationIT.java`

**Interfaces:** Consumes Task 1; `replace(UUID passportId,String reason): PassportView`; POST `/passports/{id}/replace` {reason} -> 201; revoke(UUID id,String reason): void -> 204; reason trim, 1–1000 chars. Issue endpoint giữ body cũ nhưng conflict khi chuỗi tồn tại. PassportView thêm lifecycle fields.

- [x] **Step 1: Write failing tests.** `secondIssueConflicts`: cùng tuple không tạo root mới; `replaceTailOnly`: v1 đã có v2 -> 409; `canReplaceRevokedTail`: qua readiness thì tạo v3; `twoIssuesOneRoot`/`twoReplacementsOneChild`: requests chạy đồng thời chỉ một thành công; `signFailureRollsBack`: không có version/snapshot/link mới; `revokeTwiceSingleAudit`: giữ actor/reason/time ban đầu; OWNER allowed, EDITOR/VIEWER/SYSTEM_ADMIN denied, tenant khác 404. `v3SignedCodeBound`: đổi publicCode làm signature verification false, unknown schema rejected.
- [x] **Step 2: Verify failure.** Run `.\mvnw.cmd "-Dit.test=PassportVersionIssuanceIT,PassportRevocationIT,PassportMerkleIssuanceIT" verify`; expect failed assertions/missing implementation, not an environment error.
- [x] **Step 3: Implement.** Khóa pessimistic product row cho mọi issue/replace, sau khóa re-read tail và readiness/locked period. Shared builder tạo publicCode, schemaVersion=3, versionNumber, previousPublicCode (null cho root) và các trường v2; ký/snapshot/save trong transaction. Không ký lại bản cũ. Unique guard bổ trợ transaction. V3 root cũng có versionNumber=1. Chỉ cho replace trong cùng tuple lấy từ passport, không từ client. Audit issue/replace/revoke lưu actor/reason không token/payload nhạy cảm dư thừa; serialize revoke trên passport row, repeated revoke trả success không audit trùng. Không đổi quy tắc readiness để cho demo qua bằng mọi giá.
- [x] **Step 4: Verify pass.** Run the same command; expect all named tests PASS, no skipped integration scenarios.
- [x] **Step 5: Commit.** Stage only this task's listed files and commit `feat(passport): K6 cấp thay thế và thu hồi có audit`.

### Task 3: Đồng bộ xác minh, Merkle và giao diện

**Files:**
- Modify: `backend/src/main/java/com/ecotrace/passport/MerkleProofService.java`, `PassportReadinessService.java`, `PassportService.java`
- Modify: `frontend/src/api/passports.ts`, `frontend/src/types/domain.ts`, `frontend/src/lib/merkle.ts`, `frontend/src/queries/usePassports.ts`
- Modify: `frontend/src/pages/passports/PassportsPage.tsx`, `PassportDetailDrawer.tsx` (cùng thư mục passports)
- Modify: `frontend/src/pages/verify/PublicVerifyPage.tsx`, `DocumentMembershipCard.tsx` (cùng thư mục verify)
- Modify: `frontend/src/i18n/vi.json`, `frontend/src/i18n/en.json`
- Test: `backend/src/test/java/com/ecotrace/passport/PassportVersionVerificationIT.java`, `frontend/src/test/passport-versions.test.tsx`, `frontend/src/test/merkle.test.ts`, `frontend/src/test/document-membership.test.tsx`
- Create: `docs/passport-versions.md`

**Interfaces:** Consumes Task 1–2. Public verify/proof status dùng LifecycleView, signatureValid riêng. `passportsApi.replace(id:string,reason:string):Promise<Passport>`; `revoke(id:string,reason:string):Promise<void>`. PublicVerification và MerkleProof status union có SUPERSEDED; public DTO không có reason/actor.

- [x] **Step 1: Write failing tests.** `oldQRRetainsOwnSnapshot`: v1 proof lấy tree v1 sau v2, không tree v2; `supportedSchemas`: legacy/v2/v3 hợp lệ, unknown invalid, signed code mismatch invalid; `revokedHasValidHistoricalSignature`: signatureValid true nhưng UI hiện thu hồi; `publicHidesReasonActor`: JSON không có reason/revokedBy; `supersededProofMeansHistoricalMembership`: proof match không hiển thị hộ chiếu hiện hành; `ownerOnlyActions`: exact OWNER; `replacePendingSessionSwitch`: phản hồi phiên cũ không update phiên mới; `v1v2v3Links`: không auto redirect QR cũ, latest link đúng cả khi latest revoked.
- [x] **Step 2: Verify failure.** Run `.\mvnw.cmd "-Dit.test=PassportVersionVerificationIT,PassportMerkleServiceIT,PassportMerkleIssuanceIT" verify`; expect failed assertions/missing implementation, not an environment error.
- [x] **Step 3: Implement.** Dùng resolver chung cho list/detail/public/proof. Giữ readiness.check ở PRE_ISSUE khi cấp/thay thế; public audit(publicCode) xét đúng bản được hỏi, không đổi sang tail. Nếu UI cần trạng thái hiện hành thì đọc lifecycle tail riêng, không biến chữ ký của bản lịch sử thành chữ ký của bản mới. MerkleProofService hỗ trợ v2/v3 rõ ràng, SigningService verify publicCode cho cả hai và vẫn hỗ trợ legacy theo quy tắc cũ. Frontend membership validator chấp nhận status mới nhưng giữ hash/path/signature checks; thông báo lịch sử không phải VALID hiện tại. Drawer hiện version, previous/latest; không đưa reason/actor vào public DTO. OWNER nhập lý do và xác nhận replace/revoke; disable double click, invalidate passports/readiness/public verify/proof liên quan sau mutation, session fence như B1. Nâng hợp đồng API tài liệu cùng code.
- [x] **Step 4: Verify pass.** Run the same command; expect all named tests PASS, no skipped integration scenarios.
- [x] **Step 5: Commit.** Stage only this task's listed files and commit `feat(passport): K6 QR lịch sử và xác minh phiên bản`.

## Nghiệm thu K6

- [x] Run backend unit + integration passport/readiness/signing/Merkle liên quan; frontend full test/lint/build.
- [x] Browser với backend thật: cấp v1→v2→v3 qua readiness, xem QR cũ và proof cũ, thu hồi tail, mở lại QR v1 vẫn SUPERSEDED.
- [x] Kiểm tra concurrency bằng hai transaction/kết nối DB thật và rollback ký/snapshot thất bại; không coi test mock là bằng chứng.
- [x] Ghi `docs/superpowers/verification/2026-12-13-k6.md` với giới hạn: kỳ khóa không chỉnh số liệu trong phạm vi này, dữ liệu demo và schema mới.


Đã triển khai và kiểm chứng ngày 13/12/2026 trên nhánh `codex/b8-d2-k4-k6`; xem `docs/superpowers/verification/2026-12-13-k6.md` và ledger cho các điều chỉnh nhỏ khi thực thi. Đã review độc lập và sửa các phát hiện bằng test hồi quy; xem `docs/superpowers/verification/2026-12-13-native-final-review.md`.
