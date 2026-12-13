# K4 — Khôi phục mật khẩu và xác thực email Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Cung cấp luồng tài khoản đầy đủ qua SMTP kiểm thử với token một lần và vô hiệu phiên cũ.

**Architecture:** Tách token persistence, rate limit DB và SMTP khỏi AuthService. credentialVersion trong user/JWT được kiểm tra cho cả access/refresh; UI nhận token bằng fragment và chỉ tiêu thụ qua POST.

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

- Link scanner mở GET không reset/xác thực tài khoản (Task 1, 4).
- Hai POST cùng token chỉ một request thành công (Task 1).
- Reset xong access/refresh cũ đều bị từ chối, kể cả JWT legacy version 0 (Task 2).
- SMTP lỗi hoặc gửi lại không tạo trạng thái verified giả (Task 3).
- Wildcard /auth/** hiện public không được làm resend/status thành public (Task 3).

## Cách chạy kiểm thử

Frontend: chạy từ `frontend`; backend: từ `backend`. Windows dùng `.\mvnw.cmd`. Integration test phải chạy trên PostgreSQL thật bằng Testcontainers hoặc cấu hình kiểm thử DB riêng hiện có. Kiểm tra số test thực chạy: skipped vì thiếu Docker không được tính là nghiệm thu đạt.

Các test mới bên dưới phải chạy và thất bại vì thiếu hành vi trước khi viết implementation. Kết thúc mỗi task bằng commit chỉ các path thuộc task, không dùng `git add .`.

### Task 1: Token và rate limit bền trong DB

**Files:**
- Create: `backend/src/main/java/com/ecotrace/auth/recovery/AccountToken.java`, `AccountTokenRepository.java`, `AccountTokenService.java`, `AccountRequestLimiter.java` (cùng package recovery)
- Modify: `backend/src/main/java/com/ecotrace/organization/domain/AppUser.java`
- Create: `backend/src/main/resources/db/migration/V<N>__account_recovery.sql` (N là số tiếp theo được xác định trước triển khai)
- Test: `backend/src/test/java/com/ecotrace/auth/AccountTokenIT.java`

**Interfaces:** Produces `AccountTokenService.issue(UUID userId, Purpose purpose): String` (raw token chỉ trả trong server process); `consume(String raw, Purpose purpose, Consumer<AppUser> action): void` transaction khóa user và token; `AccountRequestLimiter.acquire(String normalizedEmail, String clientIp, Instant now): boolean`. User thêm emailVerifiedAt, credentialVersion mặc định 0, setters có phạm vi rõ.

- [x] **Step 1: Write failing tests.** `onlyHashStored`: assert persisted tokenHash != raw; `expiresAtBoundary`: now==expiresAt rejected; RESET TTL=30m, VERIFY=24h; `wrongPurposeRejected`; `resendInvalidatesOld`; `twoConsumersOnlyOneCommits`: successCount==1 và actionCount==1 qua hai transaction thật; `rateLimits`: request thứ 2 sau 59s rejected, sau 60s accepted, request thứ 6 trong 15m rejected, qua cửa sổ allowed. Kiểm tra cả khóa email và IP, restart service không xóa giới hạn.
- [x] **Step 2: Verify failure.** Run `.\mvnw.cmd "-Dit.test=AccountTokenIT" verify`; expect failed assertions/missing implementation, not an environment error.
- [x] **Step 3: Implement.** Token random 32 byte Base64url, hash SHA-256 unique, purpose/user/expiresAt/consumedAt. Serialize issue/consume theo row user để gửi lại/consume không vượt nhau; action và consumedAt cùng transaction rollback khi action lỗi. Token expired/invalid/consumed dùng cùng mã ACCOUNT_TOKEN_INVALID. Rate limit lưu hash khóa email/IP và mốc thời gian trong DB, khóa nguyên tử theo key theo thứ tự ổn định, áp dụng 60s cooldown + 5/15m; dọn bản ghi hết hạn theo job. IP mặc định remoteAddr, không tin header forwarded nếu chưa cấu hình trusted proxy. Migration user và token/rate tables, không lưu raw token.
- [x] **Step 4: Verify pass.** Run the same command; expect all named tests PASS, no skipped integration scenarios.
- [x] **Step 5: Commit.** Stage only this task's listed files and commit `feat(auth): K4 token một lần và giới hạn yêu cầu`.

### Task 2: Reset và vô hiệu JWT cũ

**Files:**
- Modify: `backend/src/main/java/com/ecotrace/auth/JwtService.java`, `JwtAuthFilter.java`, `AuthService.java`, `dto/AuthDtos.java`
- Modify: `backend/src/main/java/com/ecotrace/auth/AuthController.java`
- Create: `backend/src/main/java/com/ecotrace/auth/recovery/AccountRecoveryService.java`
- Test: `backend/src/test/java/com/ecotrace/auth/PasswordRecoveryIT.java`, `CredentialVersionTest.java`

**Interfaces:** Consumes Task 1; produces `AccountRecoveryService.resetPassword(String token, String password): void`; POST `/auth/reset-password` {token,password} -> 204. JWT claim `cv` long; missing cv == 0. `JwtService.parseAccessToken` và `parseRefreshToken` giữ interface công khai hiện có, xác minh user active và cv trước trả principal/userId.

- [x] **Step 1: Write failing tests.** `oldAccessAndRefreshRejectedAfterReset`: access protected endpoint 401, refresh 401; new login succeeds; `legacyTokensAcceptedOnlyAtZero`: token thiếu cv accepted user cv=0, rejected cv=1; `inactiveUserRejected`; `resetPolicy`: 8–72 ký tự gồm chữ và số như RegisterRequest; `failedPasswordValidationDoesNotConsume`: token còn dùng được; `doesNotAutoLogin`: reset response không có access/refresh token. Unit test version và integration rollback/HTTP.
- [x] **Step 2: Verify failure.** Run `.\mvnw.cmd "-Dtest=CredentialVersionTest" "-Dit.test=PasswordRecoveryIT" verify`; expect failed assertions/missing implementation, not an environment error.
- [x] **Step 3: Implement.** Reset qua consume mục đích RESET_PASSWORD, encode bằng PasswordEncoder hiện có, tăng credentialVersion trong cùng transaction và ghi audit không chứa password/token. Validate password trước consume. JWT lấy user active/current cv từ DB khi parse; refresh cũ không được issue lại cv mới. Đảm bảo JwtAuthFilter nhận ApiException và trả hành vi 401 hiện có. Không thêm cache version làm trì hoãn revoke. Kiểm tra constructor tests cũ khi thêm repository vào JwtService.
- [x] **Step 4: Verify pass.** Run the same command; expect all named tests PASS, no skipped integration scenarios.
- [x] **Step 5: Commit.** Stage only this task's listed files and commit `feat(auth): K4 reset mật khẩu và vô hiệu phiên cũ`.

### Task 3: Mail, xác thực email và API gửi

**Files:**
- Create: `backend/src/main/java/com/ecotrace/auth/recovery/AccountMailSender.java`, `SmtpAccountMailSender.java`, `AccountMailProperties.java`, `EmailVerificationController.java`
- Modify: `backend/src/main/java/com/ecotrace/auth/recovery/AccountRecoveryService.java`, `backend/src/main/java/com/ecotrace/auth/AuthController.java`, `AuthService.java`, `dto/AuthDtos.java`
- Modify: `backend/pom.xml`, `backend/src/main/resources/application.yml`, `backend/src/main/java/com/ecotrace/config/SecurityConfig.java`
- Create: `infra/compose.mail-test.yml`, `docs/account-recovery.md`
- Test: `backend/src/test/java/com/ecotrace/auth/AccountMailIT.java`

**Interfaces:** Produces POST `/auth/forgot-password` {email} -> 202 generic; authenticated POST `/auth/resend-verification` -> 202; public POST `/auth/verify-email` {token} -> 204; authenticated GET `/auth/email-verification` -> {emailVerifiedAt: ISO-string|null}. Auth UserDto bổ sung emailVerifiedAt. `AccountMailSender.sendReset(String email,String rawToken)`/`sendVerification(...)`: void.

- [x] **Step 1: Write failing tests.** `forgotResponseIsGeneric`: existent/missing/inactive có cùng status/body, không token; `resendRequiresLogin`: anonymous 401, active user 202, email lấy từ principal; `statusRequiresLogin`; `verificationConsumesOnce`: verifiedAt chỉ đổi lần đầu; `mailFailureDoesNotVerify`: generic response, verifiedAt null; `resendAfterFailureWorksAfterCooldown`; `mailLinksUseConfiguredOrigin`: host độc hại không ảnh hưởng URL; rate limited request trả 429 generic áp dụng cả email có/không tồn tại.
- [x] **Step 2: Verify failure.** Run `.\mvnw.cmd "-Dit.test=AccountMailIT,PasswordRecoveryIT,AccountTokenIT" verify`; expect failed assertions/missing implementation, not an environment error.
- [x] **Step 3: Implement.** Thêm starter-mail; dùng SMTP adapter và Mailpit test riêng, không sửa docker-compose.yml đang dirty. Dùng configured APP_PUBLIC_BASE_URL, không lấy Host header. Link `/reset-password#token=...` và `/verify-email#token=...`, email plain text song ngữ, không assets ngoài. Commit token transaction trước gọi SMTP; lỗi gửi được che dữ liệu, trả generic, lần resend tiếp theo thay token; không giữ transaction DB trong lúc SMTP. Đăng ký tạo tài khoản thành công rồi gửi verification bằng cùng cơ chế, lỗi SMTP không rollback account. Resend áp dụng giới hạn chung. Đặt matcher authenticated cho resend/status trước `/auth/**`, đồng thời method guard. Không log rawToken/password/URL có token; tài liệu ghi env mẫu không có secret, lỗi mail, retention và cách chạy Mailpit. Không giả đã verified cho account cũ.
- [x] **Step 4: Verify pass.** Run the same command; expect all named tests PASS, no skipped integration scenarios.
- [x] **Step 5: Commit.** Stage only this task's listed files and commit `feat(auth): K4 email xác thực và SMTP kiểm thử`.

### Task 4: Trang tài khoản và nghiệm thu email

**Files:**
- Create: `frontend/src/pages/auth/ForgotPasswordPage.tsx`, `ResetPasswordPage.tsx`, `VerifyEmailPage.tsx`
- Create: `frontend/src/components/auth/EmailVerificationNotice.tsx`, `frontend/src/lib/accountTokenLink.ts`
- Modify: `frontend/src/api/auth.ts`, `frontend/src/types/domain.ts`, `frontend/src/routes.tsx`, `frontend/src/pages/auth/LoginPage.tsx`, `frontend/src/pages/settings/SettingsPage.tsx`, `frontend/src/components/layout/AppShell.tsx`, `frontend/src/i18n/vi.json`, `frontend/src/i18n/en.json`
- Test: `frontend/src/test/account-recovery.test.tsx`

**Interfaces:** Consumes API Task 2–3; produces `readAccountToken(): string|null` đọc fragment một lần rồi replaceState bỏ token. authApi thêm forgotPassword/resetPassword/resendVerification/verifyEmail/verificationStatus với body và response đã định nghĩa. Public calls dùng retry=false tránh refresh/login side effects.

- [x] **Step 1: Write failing tests.** `mountDoesNotConsume`: opening verify/reset page -> POST count=0 kể cả StrictMode; `explicitConfirmationConsumes`: click mới POST; `fragmentRemoved`: location.hash=='' sau đọc, token không vào storage; `expiredShowsResendAdvice`; `resetSuccessReturnsToLogin`: không setSession; `unverifiedStillWorks`: banner không chặn Dashboard; `statusRefreshesAfterVerify`: dữ liệu mới verified làm mất banner; `oldSessionResponseIgnored`: logout/login khác khi resend pending không update user mới.
- [x] **Step 2: Verify failure.** Run `npm test -- src/test/account-recovery.test.tsx src/test/api-session.test.ts`; expect failed assertions/missing implementation, not an environment error.
- [x] **Step 3: Implement.** Đường dẫn auth public có form xác nhận, password/repeat và thông báo generic. Giữ token trong memory chỉ trong vòng đời trang; reload sau strip thì hiện hướng dẫn mở lại email. Banner dùng status query gắn session, nút resend có cooldown hiển thị và backend vẫn enforce. Không nhét token vào queryKey/error/toast. Khi thành công verify invalidate status; tab khác refetch on focus. Xem AppShell resources: đảm bảo các trang token dùng AuthLayout gọn không third-party asset/analytics; referrer policy no-referrer cho trang nhạy cảm.
- [x] **Step 4: Verify pass.** Run the same command; expect all named tests PASS, no skipped integration scenarios.
- [x] **Step 5: Commit.** Stage only this task's listed files and commit `feat(frontend): K4 khôi phục và xác thực email`.

## Nghiệm thu K4

- [x] Backend unit + integration auth, frontend test/lint/build; xác nhận các test JWT hiện có được cập nhật đúng, không nới xác thực.
- [x] Mailpit nhận email thực từ backend, mở link GET không đổi trạng thái; POST xác nhận hoạt động; old access/refresh đều 401 sau reset; thử token lặp và hết hạn.
- [x] Ghi bằng chứng `docs/superpowers/verification/2026-12-13-k4.md`; SMTP production và chính sách bắt buộc verified trước cấp hộ chiếu chưa thuộc nghiệm thu.


Đã triển khai và kiểm chứng ngày 13/12/2026 trên nhánh `codex/b8-d2-k4-k6`; xem `docs/superpowers/verification/2026-12-13-k4.md` và ledger cho các điều chỉnh nhỏ khi thực thi. Đã review độc lập và sửa các phát hiện bằng test hồi quy; xem `docs/superpowers/verification/2026-12-13-native-final-review.md`.
