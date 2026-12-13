# K4 — tài khoản và hộp thư kiểm thử

Demo 19/12 dùng tài khoản/dữ liệu giả lập. Email chưa xác thực vẫn dùng được chức năng hiện có. Không tự nâng mức xác minh hộ chiếu.

## Chạy Mailpit cục bộ

Từ root: `docker compose -f infra/compose.mail-test.yml up -d`.
Hộp thư: http://localhost:18025. SMTP chỉ bind localhost:11025. Đây là mail sink, không gửi email ra ngoài.

Khi chạy backend local, đặt `ACCOUNT_MAIL_ENABLED=true`, `MAIL_HOST=localhost`, `MAIL_PORT=11025`, `APP_PUBLIC_BASE_URL=http://localhost:5173`. Backend trong container phải có kết nối SMTP tương ứng; localhost trong container không phải host.

Cấu hình thêm: `MAIL_FROM`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_AUTH`, `MAIL_STARTTLS`. Không commit credential. Mail mặc định tắt; khởi động backend không tự gửi ra ngoài. SMTP timeout 3 giây. Không dùng Mailpit production.

## Hợp đồng

- POST `/api/v1/auth/forgot-password` `{email}`: 202 giống nhau cho email có/không tồn tại/bị vô hiệu; giới hạn 429.
- POST `/api/v1/auth/reset-password` `{token,password}`: 204; mật khẩu 8–72 ký tự, có chữ và số. Không trả JWT; đăng nhập lại.
- POST `/api/v1/auth/resend-verification`: cần access token, 202/429. Email lấy từ tài khoản, không từ body.
- GET `/api/v1/auth/email-verification`: cần access token; `{emailVerifiedAt:null|ISO8601}`.
- POST `/api/v1/auth/verify-email` `{token}`: 204. Mở GET không xác thực.
- Auth response bổ sung `user.emailVerifiedAt` (có thể vắng khi null).

Link dùng fragment `#token=...`, không gửi token qua query HTTP. Trang đọc token vào memory rồi bỏ fragment; tải lại trang sau đó cần mở lại link trong email. Chỉ nhấn nút xác nhận mới tiêu thụ token. Trang nhận link không tải ảnh/font từ bên thứ ba.

Token random 32 byte, DB chỉ lưu SHA-256, phân biệt mục đích; TTL reset 30 phút (`ACCOUNT_RESET_TTL`), verify 24 giờ (`ACCOUNT_VERIFY_TTL`). Gửi lại vô hiệu link cũ cùng mục đích. Khóa tài khoản bảo vệ issue/consume đồng thời. Reset tăng credentialVersion; access/refresh JWT cũ mất hiệu lực ngay khi kiểm tra tiếp theo. JWT legacy thiếu cv chỉ hợp lệ khi user version 0.

Giới hạn theo email chuẩn hóa và remote IP: cách nhau 60 giây, 5 yêu cầu/15 phút. Không tin X-Forwarded-For tùy ý. Khi chạy sau proxy cần cấu hình nguồn IP tin cậy trước thí điểm; nếu không các người dùng có thể cùng chung quota IP proxy.

SMTP lỗi vẫn trả thông báo chung; tài khoản không bị đánh dấu verified. DB token commit trước gửi SMTP, gửi lại sau cooldown tạo link mới; không có hàng đợi gửi bền trong demo. Job mỗi giờ xóa token hết hạn quá 7 ngày và limiter quá 1 ngày. Log không ghi email/token/mật khẩu hay lỗi SMTP có thể chứa dữ liệu nhạy cảm.

Trước thí điểm: nghiệm thu SMTP thật, HTTPS, backup/restore và trusted proxy; chốt riêng việc bắt buộc xác thực email trước cấp hộ chiếu. Không coi luồng demo là nghiệm thu vận hành.
