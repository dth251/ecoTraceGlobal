# Kiểm chứng B1 — 10/12/2026

Thiết kế: `../specs/2026-12-09-b1-industry-profile-design.md`.
Kế hoạch: `../plans/2026-12-10-b1-industry-profile.md`.

## Kết quả đã chạy

- Main local `6f24657` được merge vào `codex/k2-k1-g1`, giữ K1/K2/G1/G2–G4. Checkout D: có ba sửa Docker chưa commit của người dùng, không thay đổi chúng.
- Backend: `./mvnw.cmd -o verify`: **87 unit + 33 integration**, không fail/error/skip, BUILD SUCCESS. Bao gồm IndustryProfileIT hiện có, PostgreSQL và Vault Testcontainers.
- Frontend sau sửa review: `npm test`: **64 tests PASS**; `npm run lint` PASS; `npm run build` PASS. Vite vẫn có cảnh báo chunk lớn của charts/FactoryYard, không phải lỗi build.
- Browser: `E2E_BASE_URL=http://127.0.0.1:5174 LIVE_B1=1 B1_DEMO_CONTAINER=ecotrace-b1-demo-db npm run e2e -- e2e/industry-profile.spec.ts e2e/verify-passport.spec.ts`: **16 PASS** trên desktop Chromium và Pixel 5.
- Bốn browser tests dùng backend thật (hai cho mỗi loại thiết bị): luồng Onboarding + Cài đặt lưu/tải lại/xóa một override/đổi ngành; kiểm tra ba vai trò qua HTTP và giao diện. Giới hạn browser role fixture được ghi ở mục minor bên dưới; kiểm chứng HTTP và component độc lập vẫn xác nhận đủ quyền. Các test còn lại dùng API mock hoặc kiểm tra khả năng truy cập route; không gọi là xác minh Merkle thật trên DB B1.
- HTTP thật: EDITOR GET/PUT thành công; VIEWER và SYSTEM_ADMIN GET thành công nhưng PUT **403**. Fixture đổi role bằng SQL chỉ trên DB B1 disposable để tránh thêm endpoint quản trị. Không thay quyền API.
- Đã xem screenshot mobile: form một cột, trường nhập/gợi ý rõ; kiểm tra body không tràn ngang và thao tác keyboard chọn ngành trong live test. Có screenshot desktop/mobile tại `frontend/test-results/industry-profile-onboardin-72ee3-ptional-norms-live-backend--{chromium,mobile}/` (ignored).

## Môi trường demo riêng

- Frontend `http://127.0.0.1:5174`, backend `http://127.0.0.1:8082/api/v1` từ JAR build sau merge; không khởi động/chỉnh stack người dùng 5173/8080.
- Container **ecotrace-b1-demo-db**, PostgreSQL 16, chỉ bind **127.0.0.1:55435**. DB demo mới, không dùng DB người dùng hoặc DB Merkle cũ. Tài khoản tự đăng ký trong test đều là synthetic `example.test`.
- Có thể đăng ký tài khoản demo mới tại `/register` để tự xem B1; sau khi có tài khoản, vào `/settings`, tab “Ngành & định mức”. Không đưa token/mật khẩu vào report.
- B1 không gọi AI khi lưu hồ sơ hoặc đọc định mức; kết quả này không đánh giá chất lượng AI/OCR.
- Default TEXTILE vẫn là dữ liệu V10 giả định: điện 500–5.000 kWh/tấn, hao hụt 5–25%. Các số đề xuất mới của Thạch chưa nhập DB; UI dùng API và ghi nguồn/nhãn giả định. Không có migration B1, không dùng số đề xuất như số đã được xác nhận.

## Quyết định và giới hạn

- API không preview định mức ngành chưa lưu: UI ẩn số của ngành cũ, yêu cầu lưu trước khi xem; tránh thêm endpoint trong task frontend B1. Chi phí: thêm một lần lưu nếu muốn xem định mức của ngành khác.
- Giữ route Onboarding OWNER; EDITOR cập nhật hồ sơ qua Cài đặt. SYSTEM_ADMIN chỉ xem B1 theo quyền PUT thực tế. Không mở rộng quyền wizard/tab khác.
- JSON number có thể mất chính xác gần giới hạn NUMERIC(18,6): UI từ chối số không roundtrip chính xác, kể cả một số giá trị vẫn nằm trong giới hạn DB; không âm thầm làm tròn. Chi phí: doanh nghiệp có số cực lớn phải dùng giá trị biểu diễn chính xác hoặc cần mở rộng hợp đồng decimal-string sau này.
- Khi đọc hồ sơ, giữ nguyên lexeme số từ JSON trước khi parse, kể cả note chứa dấu nháy/số. Một định mức cực lớn đã lưu vẫn hiển thị đúng nguyên văn; nếu không thể gửi lại chính xác qua JSON number, chặn lưu và báo lỗi tại ô đó, thay vì âm thầm đổi giá trị khi sửa ô còn lại. Hệ quả: cần sửa/xóa định mức cực lớn đó trước khi lưu một thay đổi khác. Không đổi hợp đồng backend.
- Browser live test còn seed qua HTTP JSON nguyên văn `123456789012.123456`, đọc lên UI đúng toàn bộ chữ số, thử sửa ô hao hụt thì bị chặn thay vì ghi đè số đã lưu; GET HTTP sau đó xác nhận decimal gốc còn nguyên trên backend.
- API PUT không có version/ETag; không phát hiện sửa đồng thời. Draft chưa lưu không lưu localStorage và có thể mất khi rời trang, đã có nhắc trên UI.
- Postman CLI/MCP không có sẵn trong phiên; dùng kiểm tra HTTP được lưu trong Playwright spec có assertions thay thế. Có thể chạy lại toàn bộ, nhưng không có báo cáo workspace Postman.
- Lệnh ghép khởi động DB Merkle cũ và frontend bị automatic approval review từ chối với thông báo `blocked by policy`, không có lý do chi tiết. Không chạy lại lệnh đó; dùng DB B1 mới tách biệt và khởi động frontend riêng đã được công cụ cho phép. Không cần thao tác từ người dùng.
- Scratch các task trước đã từng bị policy chặn xóa; không đụng vào. Không stage logs/khóa/JAR/tài khoản demo/prototype.

## Review và trạng thái

Review độc lập (model gpt-6.2-astra) kết thúc; một lượt sửa, không thêm reviewer vòng hai. Mỗi lỗi được tái hiện RED trước sửa; toàn suite sau sửa GREEN. Các lỗi đã xử lý:

1. **Critical:** bind session bất biến vào mutation variables, kiểm tra trước request đầu tiên (kể cả queue offline), guard refresh/replay/token update/logout trong API client. Test chứng minh request phiên A không ghi với token B; refresh cũ không ghi đè hoặc logout B; hai request cùng phiên vẫn refresh single-flight.
2. **Important:** cached profile refetch lỗi không unmount draft; hiển thị cảnh báo và thử lại.
3. **Important:** hủy GET hồ sơ còn chờ trước khi publish PUT result; phản hồi đọc cũ không đảo ngược form đã lưu.
4. **Important:** hủy cả GET norms đầu tiên còn pending, fetch lại sau PUT; ẩn cached hints nếu refetch lỗi.
5. **Important:** bảo toàn số decimal gốc tại biên đọc và chặn roundtrip gây mất chính xác trên biên ghi, như giới hạn nêu trên.
6. **Important:** đưa nút Back vào FacilityStep, disable theo mutation tạo nhà máy đang pending để callback không nhảy qua draft B1.
7. **Important:** remount cả mutation observer theo phiên, không chỉ fields, để pending phiên cũ không khóa form phiên mới.

**Minor để lại:** browser role fixture hiện gọi addInitScript ba lần trên một page; thứ tự chạy script qua navigation không được Playwright bảo đảm. HTTP assertions dùng đúng token của từng role; component tests kiểm tra riêng OWNER/EDITOR/VIEWER/SYSTEM_ADMIN. Vì vậy không dựa riêng vào browser role assertions để kết luận phân quyền. Sau này tách mỗi role thành page/test riêng để loại khả năng flaky. Chưa sửa minor trong lượt sửa lỗi chính.

**Các phần reviewer không đánh giá — quyết định giữ phạm vi:** AI/anomaly và báo cáo upstream không phải thay đổi B1 (không khẳng định chất lượng AI); xung đột sửa đồng thời vẫn chưa có ETag/version (có thể bị lần lưu sau ghi đè); luồng quay lui wizard cũ ngoài Back mới giữ nguyên (có thể còn hạn chế tạo trùng trước đây); độ chính xác khoa học của định mức seed không xác nhận trong task này (nhãn nguồn/giả định vẫn bắt buộc).

Chưa merge nhánh tính năng vào main hoặc push. Demo DB riêng và các server localhost còn chạy để kiểm tra.

## Dọn scratch

Sau khi commit sửa review `8747d5f`, đã kiểm tra đường dẫn tuyệt đối và không có reparse point trong thư mục scratch riêng B1. Lệnh xóa `.superpowers/sdd/2026-12-10-b1-industry-profile` bị automatic approval review từ chối trước thực thi (`blocked by policy`, không nêu lý do chi tiết). Không thử cơ chế khác để xóa. Thư mục vẫn còn, đã được `.gitignore` loại khỏi Git; không ảnh hưởng chức năng và không cần người dùng thao tác để dùng B1.
