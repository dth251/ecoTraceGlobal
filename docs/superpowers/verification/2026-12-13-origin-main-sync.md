# Đồng bộ origin/main và kiểm chứng tích hợp — 13/12/2026

Nhánh: `b8-d2-k4-k6-doi-chieu-rang-buoc-tai-khoan-ho-chieu`.
Đã hợp nhất `origin/main` tại `e1f561c` (P3/B5) bằng merge commit `62c4bae`; không có xung đột. Không merge ngược vào main hoặc push remote trong lượt này.

## Kết quả trên bản đã hợp nhất

| Kiểm tra | Kết quả |
| --- | --- |
| Backend unit | 102 đạt, 0 lỗi |
| Backend integration | 62 đạt trên PostgreSQL/Docker, 0 lỗi, 0 skip |
| Frontend | 136 đạt; lint/typecheck và build production đạt |
| AI service | 216 đạt ở MOCK_MODE, 0 skip; gồm P3/B5 và hợp đồng Java/TypeScript |
| API B5 mới qua HTTP thật | `/ai/match-shipments` trả đúng MATCH/MATCH với bộ đầu vào đối chứng |
| Browser desktop/mobile | 2/2 luồng đạt trên backend JAR mới và AI đã restart sau đồng bộ |

Luồng browser gồm nhập chứng từ giả → tính phát thải/readiness → thẻ B8 → lưu/tải ràng buộc D2 → cấp bản thay thế K6 → QR/proof lịch sử và thu hồi → xác thực email tab khác → reset mật khẩu. Có kiểm tra trạng thái SUPERSEDED từ proof 404 khi trang cũ còn mở; token access/refresh cũ HTTP401 sau reset. Không rút ngắn cooldown để chạy kiểm thử.

## Các vấn đề môi trường đã xử lý

- Windows khóa JAR khi backend demo đang chạy: dừng đúng tiến trình demo, chạy lại Maven verify, rồi khởi động JAR mới.
- Image AI cũ thiếu scikit-learn: bổ sung dependency đã khai báo trong requirements vào container kiểm thử. Copy đúng tests/eval, CSV và các file hợp đồng từ checkout đã đồng bộ để các kiểm tra liên dự án không bị skip. Không copy .env hay credential.
- Restart AI để tiến trình nạp module P3/B5 mới từ bind mount; giữ MOCK_MODE=true và Mailpit cục bộ, không gọi Gemini/email production.

Backend/frontend/AI demo đã được mở lại tại các cổng cũ để tiếp tục kiểm tra giao diện. Docker image AI mới khi triển khai cần build từ requirements hiện tại, không dựa vào image cache cũ.

## Kết luận

Bản đã đồng bộ vượt qua các kiểm tra trên và không cần sửa code để hợp nhất P3/B5. Sẵn sàng push nhánh/mở PR; chưa tự push hoặc merge vào main. Các giới hạn demo và điều kiện trước thí điểm vẫn như [báo cáo Native](2026-12-13-native-final-review.md).
