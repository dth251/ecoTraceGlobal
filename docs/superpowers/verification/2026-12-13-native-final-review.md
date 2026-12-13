# B8, D2, K4, K6 — review và bàn giao Native

Phạm vi: demo ngày 19/12/2026, dữ liệu giả lập. Nhánh `codex/b8-d2-k4-k6`, base `878faf7`. Chưa merge/push hoặc nghiệm thu production.

## Review độc lập

Một reviewer độc lập đọc toàn nhánh đến `ef4b037`, thiết kế, kế hoạch và ledger. Không có Critical; có 5 Important và 3 Minor. Các phát hiện đều được sửa trong một đợt, không dispatch lại reviewer. Kết luận sau sửa dựa vào test hồi quy và suite thực chạy, không phải một lần phê duyệt độc lập thứ hai.

| Phát hiện | Sửa và bằng chứng |
| --- | --- |
| Hộ chiếu cũ vẫn báo VALID khi proof 404 trả SUPERSEDED; refresh xóa kết quả | Nhận trạng thái cả nhánh thành công/404; giữ tệp và kết quả nếu chỉ trạng thái đổi. Hai test RED→GREEN và tình huống hai tab trong browser. |
| D2 mất draft khi refetch nền lỗi | Giữ editor với dữ liệu cache, hiện lỗi riêng và khóa lưu đến khi tải lại thành công. Hai regression cho lỗi danh sách cơ sở và lỗi ràng buộc. |
| D2 bỏ qua dữ liệu đọc mới khi quay lại cơ sở cache | Form chưa sửa nhận kết quả GET mới; form có draft giữ thay đổi. Hai regression. |
| Reset chậm đăng xuất phiên mới | So sánh sessionVersion trước khi đăng xuất; reset đúng phiên xóa cả context/cache. Hai regression. |
| Xác thực email tab khác không cập nhật Dashboard | Bật focus refetch và tín hiệu storage chỉ chứa timestamp, không chứa token/email. Regression theo default QueryClient thực tế và browser hai tab. |
| Thiếu thời điểm cấp/thu hồi | Hiện time/dateTime bản địa hóa trong phần lịch sử. Regression DOM. |
| Link sửa cho SYSTEM_ADMIN/kỳ khóa | Link dùng đúng OWNER/EDITOR và trạng thái kỳ. Hai regression. |
| Lỗi mạng được báo nhầm link hết hạn | Chỉ ACCOUNT_TOKEN_INVALID mới báo link không hợp lệ; lỗi tạm thời cho phép thử lại. Hai regression reset/verify. |

Ba phát hiện được reviewer xếp Minor cuối bảng được nâng thành Important khi xử lý: timestamp và quyền nằm trong thiết kế đã duyệt; thông báo sai có thể khiến người dùng bỏ liên kết khôi phục còn hợp lệ. Không còn phát hiện đã biết bị bỏ lại trong phạm vi này.

## Kiểm chứng

- Backend: 94 unit + 62 integration trên PostgreSQL thật, 0 lỗi/skip; có cả Vault integration.
- Frontend: 136 test; lint/typecheck và build production đạt. Build vẫn cảnh báo bundle lớn ở các phần chart/3D có sẵn.
- Browser: desktop 1366px và mobile 390px qua backend/PostgreSQL thật, AI `MOCK_MODE=true` và Mailpit. Chứng từ giả được nhập, tính và xét readiness trước cấp hộ chiếu; không tắt readiness để chạy demo.
- Mailpit nhận email thật cục bộ; không gửi email ra ngoài. Reset không tự đăng nhập; access/refresh cũ trả HTTP401 và mật khẩu mới đăng nhập được.
- Migration V16/V17 mới; test legacy tạo dữ liệu trước V17 rồi migrate, không ký lại nội dung cũ.
- Checkout ban đầu vẫn chỉ có hai thay đổi của người dùng: `.env.example`, `docker-compose.yml`; không đưa vào nhánh.

Chi tiết từng task: [B8](2026-12-13-b8.md), [D2](2026-12-13-d2.md), [K4](2026-12-13-k4.md), [K6](2026-12-13-k6.md).

## Quyết định khi thực thi và chi phí nếu cần đổi

1. Query tests dùng API spy/fetch stub theo mẫu B1 thay cho MSW; routing được kiểm chứng lại qua browser/backend thật. Đổi harness chỉ ảnh hưởng test.
2. Invalidation nằm ở các page đang thực hiện mutation, vì query-only hooks chưa có mutation. Nếu chuyển mutation sang hook sau này phải chuyển invalidation cùng.
3. Danh sách cơ sở D2 có cache theo phiên riêng; tránh dùng cache tenant cũ. Chi phí là một query độc lập có thể trùng đọc với danh sách chung.
4. Token repository dùng JDBC record thay cho JPA entity, cùng datasource/transaction; tránh cache persistence giữ trạng thái consumed cũ. Cần giữ khóa tài khoản khi mở rộng issue/consume.
5. Shared builder cấp hộ chiếu giữ private trong PassportService để có một ranh giới transaction và không thay constructor của các consumer; class lớn hơn, có thể tách sau.
6. Commit auth/reset/mail và commit issue/proof được ghép theo hợp đồng thay đổi đồng thời, tránh phiên bản trung gian không chạy; không thể cherry-pick các nửa tương thích độc lập.
7. D2 giới hạn tối đa 16 chữ số phần nguyên và 2 chữ số thập phân theo NUMERIC(18,2), tránh làm tròn/overflow âm thầm. Nhu cầu độ chính xác cao hơn cần migration và hợp đồng mới.
8. Các việc reviewer không đánh giá vì ngoài phạm vi được giữ theo thiết kế: chống ghi đè nhiều người, SMTP production, trusted proxy và sửa số liệu kỳ đã khóa. Chi phí/giới hạn: có thể ghi đè đồng thời; chưa gửi mail vận hành; proxy chưa cấu hình có thể làm người dùng chung quota IP; bản thay thế demo có thể dùng lại số liệu cũ. Các phần này phải được nghiệm thu riêng trước thí điểm tương ứng.

## Vận hành lại kiểm thử browser

Xem `frontend/e2e/demo-19dec-native.spec.ts`. Chỉ chạy khi bật `E2E_NATIVE_DEMO=1`, có backend local 8080, frontend 5173, PostgreSQL riêng, AI MOCK_MODE và Mailpit 18025/11025. Kiểm thử tự tạo doanh nghiệp/chứng từ giả và chờ giới hạn gửi email thật; không giảm cooldown để làm test nhanh.

```powershell
$env:E2E_NATIVE_DEMO='1'
$env:E2E_BASE_URL='http://localhost:5173'
npx playwright test e2e/demo-19dec-native.spec.ts --project=chromium --workers=1
```

Lệnh chạy từ `frontend`. Không chạy test này trên dữ liệu doanh nghiệp thật.


Cập nhật sau đổi tên nhánh và đồng bộ origin/main P3/B5: [báo cáo kiểm chứng mới nhất](2026-12-13-origin-main-sync.md). Các số kiểm thử phía trên ghi nhận mốc trước đồng bộ.
