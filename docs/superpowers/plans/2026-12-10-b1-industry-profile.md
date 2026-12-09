# B1 Industry Profile Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking. Người dùng đã chọn tự triển khai trong chat này; giữ phương thức đó, một reviewer độc lập cuối đợt.

**Goal:** Doanh nghiệp khai báo ngành và hai định mức tùy chọn trong Onboarding, đọc/sửa lại cùng hồ sơ trong Cài đặt.

**Architecture:** Một biểu mẫu có dữ liệu/query dùng chung, hai wrapper cho Onboarding và Cài đặt. Dùng GET/PUT hồ sơ ngành và GET định mức đang áp dụng hiện có, không đổi hợp đồng backend. Tích hợp main vào worktree tính năng trước khi sửa code, giữ các commit tính năng trước và checkout chính của người dùng.

**Tech Stack:** React 18, TypeScript, TanStack Query 5, Zustand, i18next, Tailwind, Vitest/Testing Library, Playwright; Spring Boot/PostgreSQL hiện có cho kiểm chứng thật.

**Spec:** `docs/superpowers/specs/2026-12-09-b1-industry-profile-design.md` (được duyệt 10/12/2026).

## Global Constraints

- Một component biểu mẫu; wrapper Onboarding và tab Cài đặt điều phối nút/callback. Không thêm thư viện, wizard engine, form engine, endpoint hoặc bảng dữ liệu mới.
- Dropdown: Dệt may (TEXTILE), Thép/nhôm (STEEL), Đồ gỗ (FURNITURE), Khác (OTHER).
- Điện >= 0; hao hụt >= 0 và < 100; zero khác rỗng. Không âm thầm làm tròn giá trị vượt numeric(18,6).
- PUT là thay thế toàn bộ danh sách override; giữ note của metric còn lại. Không autosave, không gán mặc định ngành vào input tự khai.
- Chỉ OWNER/EDITOR ghi; SYSTEM_ADMIN không được ghi dù usePermission có thứ bậc cao hơn. Giữ route guard OWNER cho toàn bộ Onboarding.
- Nội dung VI/EN qua cơ chế dịch hiện có, nhãn liên kết ô nhập, bàn phím truy cập được, bố cục một cột trên mobile.
- Không cập nhật số P2, không migration B1, không tách TEXTILE, không thêm B8/D2 hoặc thay đổi hộ chiếu đã ký.
- Không reset hoặc ghi đè checkout D:, không tự merge nhánh tính năng vào main/push.

## Review Focus

1. Rỗng, zero và số vượt numeric(18,6): zero phải được gửi, rỗng phải bỏ metric, số ngoài giới hạn phải bị chặn (Task 1/2).
2. Đổi tenant/phiên đăng nhập trong lúc GET/PUT đang chờ: không hiển thị hoặc ghi kết quả của phiên trước vào form mới (Task 1/2).
3. PUT thành công nhưng GET định mức lỗi: báo đã lưu và thử tải lại, không gửi lại PUT hoặc chặn Onboarding (Task 2/3).
4. Refetch nền và đổi ngành chưa lưu: không đè draft hoặc hiển thị định mức ngành cũ; giữ note và override không bị xóa (Task 2).
5. SYSTEM_ADMIN và EDITOR ở các điểm vào khác nhau: không suy ra quyền ghi từ thứ bậc; không mở rộng tab OWNER hoặc wizard (Task 3/4).

## File map

- Modify: `frontend/src/types/domain.ts`, `frontend/src/api/organization.ts`, `frontend/src/queries/keys.ts` — kiểu dữ liệu và hợp đồng đọc/ghi B1.
- Create: `frontend/src/queries/useIndustryProfile.ts` — đọc/lưu hồ sơ và định mức đang áp dụng; key theo tenant và phiên.
- Create: `frontend/src/lib/industryProfile.ts` — chuyển draft thành request với validation numeric(18,6), giữ note; không phụ thuộc React.
- Create: `frontend/src/components/organization/IndustryProfileForm.tsx` — một biểu mẫu B1 dùng chung.
- Create: `frontend/src/pages/onboarding/steps/IndustryStep.tsx`, `frontend/src/pages/settings/IndustryProfileTab.tsx` — wrapper hai điểm vào.
- Modify: `frontend/src/pages/onboarding/OnboardingPage.tsx`, `frontend/src/pages/settings/SettingsPage.tsx`, `frontend/src/i18n/vi.json`, `frontend/src/i18n/en.json`.
- Create tests: `frontend/src/test/industry-profile.test.ts`, `frontend/src/test/industry-profile-form.test.tsx`, `frontend/src/test/industry-profile-pages.test.tsx`, `frontend/e2e/industry-profile.spec.ts`.
- Modify: `frontend/playwright.config.ts` để mobile chạy thêm spec B1; `docs/task-backlog.md` trạng thái B1, và tạo `docs/superpowers/verification/2026-12-10-b1-industry-profile.md` ghi bằng chứng.
- Existing backend verification reference: `backend/src/test/java/com/ecotrace/organization/IndustryProfileIT.java`; không thay đổi endpoint.

### Task 1: Nền main, hợp đồng dữ liệu và chuyển request

**Interfaces:** Thêm `Industry`, `NormMetric`, `IndustryProfile`, `UpdateIndustryProfileRequest`, `EffectiveNorms` khớp DTO backend. Thêm `organizationApi.industryProfile(): Promise<IndustryProfile>`, `updateIndustryProfile(body: UpdateIndustryProfileRequest): Promise<IndustryProfile>`, `effectiveNorms(): Promise<EffectiveNorms>`; dùng path tương đối như client hiện có.

`IndustryProfileDraft = {industry: Industry; electricity: string; materialLoss: string}`. `buildIndustryProfileRequest(draft: IndustryProfileDraft, saved: IndustryProfile): UpdateIndustryProfileRequest` trả đủ metric có giá trị; ném lỗi có mã field khi input sai. Query hook `useIndustryProfile()` cung cấp `profileQuery`, `normsQuery`, `saveMutation` và `canWrite` theo OWNER/EDITOR. Chỉ cho query chạy khi có tenant và phiên hợp lệ.

- [x] Đọc lại spec, AGENTS.md nếu có, trạng thái cả hai checkout và lịch sử main. Trên worktree tính năng, merge **main local** (main đã kéo code, không lấy origin/main cũ thay cho main). Giải quyết xung đột theo chức năng cuối cùng: giữ K1/K2/G1/G2–G4, giữ cập nhật AI/tài liệu main; không sửa checkout D:. Kiểm tra diff tích hợp trước khi làm B1; commit merge nếu cần.
- [x] Viết test cho request builder và query isolation trong `industry-profile.test.ts`. Các assertion chính:
  ```ts
  expect(buildIndustryProfileRequest({industry:'TEXTILE',electricity:'0',materialLoss:''}, saved))
    .toEqual({industry:'TEXTILE',norms:[{metric:'ELECTRICITY_KWH_PER_T',value:0,note:'kept'}]});
  // saved fixture có electricity note='kept' và loss override; loss bị bỏ, note electricity giữ.
  expect(() => buildIndustryProfileRequest({...draft, materialLoss:'100'}, saved)).toThrow();
  expect(() => buildIndustryProfileRequest({...draft, electricity:'1000000000000'}, saved)).toThrow();
  expect(() => buildIndustryProfileRequest({...draft, electricity:'0.0000001'}, saved)).toThrow();
  ```
  Bổ sung số âm, Infinity/NaN, tối đa 999999999999.999999, số dạng exponent phải được chuẩn hóa/kiểm tra chính xác hoặc từ chối rõ ràng. Không dùng phép so sánh số float để vô tình chấp nhận làm tròn sát 100. Query test đổi tenant/phiên với response trì hoãn: cache mới không lấy dữ liệu phiên cũ.
- [x] Chạy `npm test -- src/test/industry-profile.test.ts` tại frontend; xác nhận fail do phần B1 chưa tồn tại.
- [x] Thêm types/API/keys/hook và builder theo interface. Kiểm tra decimal bằng chuỗi trước chuyển sang JSON number; nếu số không roundtrip giữ đúng giá trị decimal đã chuẩn hóa thì báo lỗi precision thay vì âm thầm làm tròn. Key chứa tenant và dấu hiệu phiên trong bộ nhớ, không đưa raw token vào key/devtools. Khi save bắt đầu, chụp identity; chỉ cập nhật cache/callback nếu phiên vẫn khớp. Dùng cơ chế hủy/refetch sẵn có; không tạo store mới.
- [x] Chạy lại test đã thêm; kết quả PASS. Commit riêng phần hợp đồng và dữ liệu bằng danh sách file cụ thể.

### Task 2: Biểu mẫu dùng chung, lỗi và định mức đang áp dụng

**Files:** component chung, hai file locale, `industry-profile-form.test.tsx`; helper/hook Task 1 nếu cần hoàn thiện tương tác.

**Interfaces:** `IndustryProfileForm({mode, onSaved}: {mode:'onboarding'|'settings'; onSaved?: (profile:IndustryProfile)=>void}): JSX.Element`. Component dùng hook Task 1; callback chỉ chạy sau PUT thành công trong đúng phiên, không đợi GET định mức. Form được remount theo tenant/phiên để loại draft cũ.

- [x] Viết component tests render với QueryClientProvider/i18n/authStore theo mẫu repo, mock API có chủ đích: hồ sơ mới chọn TEXTILE nhưng chưa PUT; hồ sơ cũ STEEL/zero/note không bị ghi đè; xóa một ô gửi đúng danh sách; refetch nền không đè draft; GET hồ sơ lỗi chỉ có retry, không có form ghi rỗng.
- [x] Bổ sung tests cho đổi ngành không hiện số ngành cũ; sửa draft hiện nhắc số áp dụng của lần lưu trước; OTHER không có mặc định; origin ORGANIZATION khác INDUSTRY_DEFAULT và assumption/source hiện đúng. Với PUT lỗi/403 giữ draft; hai lần submit khi pending chỉ một PUT; PUT thành công + GET norms lỗi vẫn báo đã lưu và retry chỉ GET. Đổi tenant hoặc logout/login cùng tenant trong khi response pending không làm xuất hiện dữ liệu/callback cũ. Đổi ngôn ngữ VI/EN hiển thị đúng label/status.
- [x] Chạy `npm test -- src/test/industry-profile-form.test.tsx`, xác nhận fail trước implementation.
- [x] Thực hiện component và bản dịch: field có label, validation theo builder; giữ nguyên số/note khi đổi ngành; trạng thái loading/read-only/pending/dirty/success/error phân biệt. Gợi ý dùng `EffectiveNorms` thật chỉ khi ngành khớp; không hiển thị placeholder API như giá trị mặc định. Giữ draft khi refetch, cho refetch cập nhật baseline khi form chưa sửa. Nút và input bị khóa lúc lưu; không mở rộng shared UI nếu chỉ B1 cần sửa — có thể dùng native select có style để đáp ứng nhãn/keyboard thay vì sửa Select toàn repo.
- [x] Chạy test Task 1+2, kỳ vọng PASS; kiểm tra nhãn bằng Testing Library `getByRole`/`getByLabelText`. Commit component và các file liên quan.

### Task 3: Tích hợp Onboarding và Cài đặt

**Interfaces:** `IndustryStep({onCompleted}:{onCompleted:()=>void}): JSX.Element` gọi form mode onboarding; `IndustryProfileTab(): JSX.Element` dùng form mode settings. Wrapper không sao chép logic lưu.

- [x] Viết `industry-profile-pages.test.tsx`: OWNER thấy bốn bước và chỉ sang Nhà máy sau PUT thành công, không gọi tạo nhà máy do lưu B1; EDITOR thấy tab B1 và sửa được nhưng không thấy tab Doanh nghiệp/Người dùng; VIEWER/SYSTEM_ADMIN chỉ xem B1, không có submit. Giữ guard `/onboarding` min OWNER; test route EDITOR không được mở wizard. SYSTEM_ADMIN vào được route theo guard cũ nhưng B1 không cho ghi/tiếp tục, có đường về Dashboard. PUT thành công khi GET norms lỗi vẫn chuyển bước.
- [x] Chạy `npm test -- src/test/industry-profile-pages.test.tsx`, xác nhận fail.
- [x] Thêm wrappers, mở rộng state bước `1|2|3|4`, dịch title/progress đúng thứ tự; bảo toàn callback tạo Facility/Product/Period hiện hữu. Settings thêm tab B1 riêng cho mọi tenant user; tab OWNER giữ điều kiện cũ. Không thay đổi route guard hay quyền backend. Thêm nhắc liên hệ người có quyền cho chế độ chỉ xem và link Dashboard theo spec.
- [x] Chạy tests ba file B1 và `npm run lint`; kết quả PASS. Commit tích hợp.

### Task 4: Kiểm chứng trình duyệt, backend thật và bàn giao

**Interfaces:** `industry-profile.spec.ts` gồm luồng mock có nhãn rõ ràng và luồng live chỉ đăng ký khi `LIVE_B1=1`. Luồng live tự tạo tổ chức/account demo riêng bằng API register hoặc UI register, không chạm dữ liệu người dùng. Base URL theo `E2E_BASE_URL`; frontend phải trỏ backend cùng phiên bản. Không ghi token/mật khẩu vào report hoặc Git.

- [x] Viết browser checks: OWNER mới lưu B1 trống sang Nhà máy; Cài đặt nhập điện 3500/hao hụt12, tải lại còn đúng; xóa điện, hao hụt12 vẫn còn; đổi OTHER không có gợi ý cũ; VIEWER không có thao tác ghi. Mock cases phải ghi rõ nguồn mock, live không intercept request hồ sơ/norms. Thêm B1 vào testMatch mobile hiện chỉ chạy verify-passport; không loại spec cũ.
- [x] Chạy lần đầu để bắt lỗi tích hợp; sửa tối thiểu và chạy lại. Với live, tạo dữ liệu disposable trong DB/container riêng hoặc môi trường demo đã xác nhận riêng; giữ backend user stack 8080/5173. Kiểm tra GET/PUT tải lại và 403 cho VIEWER/SYSTEM_ADMIN bằng request thật; dùng luồng tạo role/test fixture hiện có, không thêm endpoint quản trị demo. Nếu cần fixture DB thì chỉ trên DB riêng và ghi rõ điều đó.
- [x] Kiểm chứng cuối tại frontend: `npm test`, `npm run lint`, `npm run build`; với demo server đang chạy, `$env:E2E_BASE_URL='http://127.0.0.1:5174'; $env:LIVE_B1='1'; npm run e2e -- e2e/industry-profile.spec.ts e2e/verify-passport.spec.ts`. Nếu port đã dùng, chọn port trống và cập nhật URL nhất quán; không thay process của người dùng. Kiểm tra screenshot desktop/mobile và keyboard. Chạy `./mvnw.cmd -o verify` tại backend sau tích hợp main để kiểm tra cả B1 sẵn có và Merkle/KMS còn giữ; nếu Maven offline thiếu artifact thì dùng chế độ online và ghi kết quả thật.
- [x] Review toàn diff B1 và phần merge liên quan bằng một reviewer độc lập theo execution skill; sửa các lỗi cần thiết, chạy lại kiểm tra bị ảnh hưởng. Không dispatch implementer subagents.
- [x] Cập nhật backlog trạng thái B1 hoàn thành **trên nhánh** nếu đủ bằng chứng; report ghi số test, live/mocked, URL demo, source dữ liệu định mức, giới hạn precision và trạng thái main/chưa merge. Nếu kiểm chứng còn chặn, giữ trạng thái đúng thực tế thay vì đánh dấu hoàn tất. `git diff --check` và commit chỉ các file cần thiết; không stage `.superpowers/`, `.playwright-mcp/`, khóa/token/demo logs. Không tự xóa scratch đã từng bị policy chặn hoặc gộp việc cleanup vào B1.

## Self-review

Đã đối chiếu toàn bộ spec: Task 1 giữ dữ liệu/giới hạn decimal và tenant; Task 2 xử lý nhập liệu/gợi ý/lỗi/VI-EN; Task 3 giữ quyền và luồng hai điểm vào; Task 4 chứng minh trình duyệt/backend thật và giữ tính năng nhánh trước. Năm Review Focus đều có test cụ thể ở task sở hữu. Không đổi API hay thêm dependency; phạm vi vẫn B1.

## Handoff

Người dùng đã duyệt kế hoạch và thực thi ngày 10/12/2026; đã thực hiện cả bốn task, sửa review trong một lượt và kiểm chứng. Bằng chứng: docs/superpowers/verification/2026-12-10-b1-industry-profile.md. Phương thức đã chọn từ trước: tự triển khai trong chat này, dùng executing-plans; không yêu cầu chọn lại phương thức.
