# EcoTrace · Bàn giao kỹ thuật ngày 17/12/2026

## Đối chiếu hóa đơn trên web và Windows

Tại trang Chứng từ, mở **Mở hóa đơn tại máy** trong phần Scope 2. Đợi bộ đọc tải xong, sau đó có thể ngắt mạng. Trang độc lập `/offline.html` dùng chung bộ đọc, chạy không cần đăng nhập, không gọi API tính toán. Bản Windows phục vụ trang này trên 127.0.0.1 bằng tệp được nhúng sẵn.

1. Mở XML UTF-8, PDF tối đa 5 trang không đặt mật khẩu hoặc ảnh JPEG, PNG, WebP. Mỗi tệp tối đa 15 MB. XML giới hạn 2 triệu ký tự, từ chối DTD và entity.
2. Chọn ô để tìm dòng gốc. Đối chiếu kỳ và điện năng tiêu thụ. Bộ đọc nhận một số nhãn thông dụng, gồm StartDate, EndDate, Quantity, Unit, TuNgay, DenNgay, SLuong và DVTinh. Bố cục khác có thể phải nhập tay. Với số in trên hóa đơn Việt Nam, dấu chấm có thể phân nhóm nghìn. XML dùng dấu chấm thập phân. Các trường OCR khác nhau giữa hai lần đọc sẽ để trống.
3. Chọn nhóm cần che, bỏ một dòng bị che nhầm hoặc kéo để che thêm vùng. Tắt che chỉ tác động đến phần xem tại máy. Nhận diện tự động có thể bỏ sót, nhất là chữ xoay, mã QR và dòng không có nhãn. Không chia sẻ ảnh chụp màn hình hoặc tệp gốc.
4. Duyệt dữ liệu. JSON và XML ghi đúng trường đã chọn. PNG và PDF là bản tóm tắt dựng mới, không giữ bố cục gốc. Bản PDF chỉ chứa ảnh tóm tắt, không mang theo chữ ẩn, ảnh gốc, QR, liên kết hay tên tệp đầu vào. Không đưa dữ liệu thô vào bộ nhớ lưu trữ của web. Tệp tải xuống được lưu trên máy theo thiết lập trình duyệt.
5. Muốn chuyển sang EcoTrace, chọn đủ bốn trường và tải JSON, rồi nhập tại **Chứng từ**. Trên web có thể bấm **Điền vào biểu mẫu Scope 2** trực tiếp. Kiểm tra lại nhà máy, kỳ, lượng điện và đơn vị trước khi bấm tính. Chỉ API web mới tra hệ số theo vùng, thời điểm và lịch sử điện. [Hợp đồng S2](scope2-web.md) có các ca đối chiếu.
6. **Hủy và xóa bản xem** bỏ bản đang duyệt. Đóng thẻ và cửa sổ chương trình khi xong. Hủy không xóa tệp đã tải trước đó.

Phép tính thử trên máy dùng cố định **S2-SAMPLE v1** từ bộ dữ liệu giả lập. 1.000 kWh × 0,6592 = 659,2 kg CO₂e. 1,25 MWh = 1.250 kWh, cho 824 kg CO₂e. Không dùng con số này để báo cáo phát thải doanh nghiệp.

### Dựng và kiểm thử lại

Trên Windows x64 có .NET Framework 4.8, Chrome hoặc Edge và Node 20 trở lên, chạy từ thư mục gốc trong PowerShell. Máy nhận bản đã đóng gói không cần Node, Python hay Tesseract cài riêng.

```powershell
Set-Location frontend
npm ci
npm run build
$env:CHROME_CHANNEL = 'chrome'
npm run test:scope2
Set-Location ..
.\desktop\build.ps1
Set-Location frontend
node scripts/test-desktop.mjs
Set-Location ..
.\desktop\package.ps1
```

Bản chạy nằm tại `desktop/out/EcoTrace.exe`. Chương trình dùng trình duyệt mặc định. Mở trên máy có Edge hoặc Chrome hiện đại. Bản dựng nội bộ chưa ký mã. `Smoke.exe` dùng chung mã nguồn và tài nguyên với bản giao diện, chạy ở chế độ tự động. Chưa nghiệm thu trên máy sạch hoặc tại doanh nghiệp.

Gói `desktop/out/EcoTrace-Windows.zip` chứa ứng dụng, hướng dẫn, thông tin thư viện và bốn ví dụ. Không đưa tệp thực thi lên Git.

### Dữ liệu và giới hạn đối chứng

Script sinh hai hóa đơn hư cấu A và B, mỗi hóa đơn có XML, PDF chữ, PDF scan và bốn ảnh nghiêng, mờ, lóa, nén. A và B dùng hai bố cục, mọi biến thể cùng nguồn giữ cùng tập. Dùng A để phát triển và B để kiểm tra bố cục khác. Đã xem kết quả B khi chỉnh bộ đọc, nên cần tập mới để ước lượng độc lập. Không có chứng từ doanh nghiệp trong bộ mẫu. Danh mục, đáp án và số liệu chi tiết sinh tại `frontend/scope2-samples/{manifest,results}.json`. Không commit các tệp phát sinh này.

Playwright ngắt mạng sau khi bộ đọc sẵn sàng, đo đến khi có màn hình đối chiếu, sửa theo đáp án, kiểm tra phép tính, tải bản xuất và hủy. Thời gian không gồm tải bộ đọc, sửa tay hay ghi tệp. Chi phí API ngoài bằng 0, không đo điện năng máy. Đây là thử nghiệm trên hai hóa đơn, chưa đủ kết luận độ chính xác thực tế hoặc cam kết không rò rỉ ở mọi môi trường.

S2-05 dùng `python scripts/bench_local_vision.py --model gemma3:4b` sau khi sinh mẫu, với Ollama và mô hình thị giác đã có trên máy ngắt mạng. Script chỉ gọi 127.0.0.1, so OCR, mô hình và cách điền ô trống từ mô hình trên tám ảnh giả lập. Xem `vision.json` để biết trường sai và thời gian từng lượt. Máy kiểm tra không có dịch vụ này, vì thế chưa có số liệu mô hình và chưa bật mô hình cho chứng từ người dùng.

### Kết quả đã chạy ngày 17/12

Windows x64, Ryzen 5 5500U, khoảng 7 GiB RAM khả dụng cho hệ điều hành, Chrome 158.0.8127.109. Thời gian có thể thay đổi khi các bộ test khác chạy cùng máy.

| Phép đo | Web đã build | Gói Windows, bản kiểm thử |
|---|---:|---:|
| Trường đúng trước khi duyệt | 54/56 | 54/56 |
| Tệp đúng cả bốn trường trước khi duyệt | 12/14 | 12/14 |
| Tệp đúng sau khi điền theo đáp án | 14/14 | 14/14 |
| Trung vị thời gian đọc | 3.422,5 ms | 6.361,5 ms |
| P95 | 5.609 ms | 10.144 ms |
| Yêu cầu mạng của trang sau khi sẵn sàng | 0 | 0 |

Hai lỗi đều trên ảnh lóa. Ảnh A thiếu ngày bắt đầu, ảnh B có hai lần đọc điện năng không nhất quán. Cả hai trường được để trống để nhập lại. Các tệp còn lại khớp đáp án. Sau sửa, chênh lệch với phép tính tay bằng 0 kg CO₂e trên 14 tệp. Mọi trường đều yêu cầu người dùng duyệt. Không dùng kết quả sau sửa để báo độ chính xác OCR tự động.

Mỗi lượt chạy kiểm tra 56 tệp xuất, gồm JSON, XML, PDF và PNG, cùng một lượt hủy không tải tệp. JSON và XML được so toàn bộ nội dung. Với PDF và PNG, kiểm tra chữ ký định dạng hoặc mở lại PDF, dò chuỗi đánh dấu trong byte xuất, kiểm tra tiêu đề và chú thích PDF. Chưa kiểm tra độc lập mã QR bằng bộ giải mã, bộ nhớ đệm hệ điều hành hay toàn bộ nhật ký của trình duyệt.

## Dữ liệu và AI

Chạy trong `ai-service` với môi trường Python của dự án.

- **P3** dùng `python eval/p3.py acceptance --dataset <thu-muc-rieng>`. Chỉ đạt bước kiểm tra cấu trúc khi 30–50 tệp không trùng, có SHA-256 khớp và nhãn đã duyệt hết. Quyền sử dụng, nguồn gốc và việc che dữ liệu cần xác nhận riêng. Đặt mẫu thật ngoài Git. Lệnh này không gửi dữ liệu cho Gemini.
- **A3** dùng `python eval/build_training_set.py`, sau đó `python eval/train_confidence.py --require-feedback --model-out output/candidate.json --reports-dir output` sau khi tạo thư mục output. Lấy phản hồi mới nhất trên mỗi lần trích xuất, giữ riêng dataset_holdout2. Thử nghiệm tự động ghi bốn phản hồi mô phỏng với tám trường, hai lỗi sửa, kiểm tra thống kê nguồn trong mô hình ứng viên. Không thay mô hình đang chạy và không suy diễn kết quả trên dữ liệu thật.
- **M1 và D6** đặt GEMINI_API_KEY trong biến môi trường hoặc tệp .env đã được bỏ qua bởi Git và đặt MOCK_MODE=false. Chạy `python eval/verify_gemini.py` với mẫu nhỏ trước, sau đó `python eval/verify_gemini.py --full` để đo 112 nhãn và 6 mô tả mơ hồ. Lệnh có phí API khi chạy thật, chỉ dùng dữ liệu mẫu. Nếu dùng phương án dự phòng, chương trình trả mã lỗi. Xem chi tiết tại `output/m1-live-full.json`. Kết quả M1 ngoại tuyến không thay thế cho phép đo này.

## Hạ tầng

- **K1** dùng [quy trình TLS](production-deployment.md). Khi đã có domain, DNS và chứng chỉ, chạy `python scripts/check_https.py <ten-mien>` để kiểm tra chuyển hướng, hostname, chuỗi chứng chỉ, hạn còn lại và trang xác minh. Có thể gọi `sh /duong-dan/EcoTrace/scripts/renew-proxy.sh /duong-dan/EcoTrace` từ deploy hook Certbot. Kiểm tra cấu hình Nginx trước khi reload. Không có thao tác thay DNS hay gia hạn tên miền trong đợt kiểm thử cục bộ.
- **K4** Compose đã truyền APP_PUBLIC_BASE_URL và biến SMTP. Mặc định thư vẫn tắt. Cấu hình máy chủ, người gửi, tài khoản và TLS trong môi trường triển khai trước khi bật ACCOUNT_MAIL_ENABLED.
- **K5** cấu hình BACKUP_DIR riêng có quyền truy cập hạn chế, ngoài thư mục Git. Sau khi ứng dụng đã tạo CSDL, chạy `docker compose --env-file .env.production -f docker-compose.prod.yml --profile backup up -d --build backup`. Job tạo bản sao PostgreSQL và SQLite từ volume AI chỉ đọc, kiểm tra khả năng đọc, tạo mốc .success, giữ 14 ngày. Chạy lại sau 24 giờ khi thành công hoặc 15 phút khi thất bại. Docker báo unhealthy nếu không có mốc thành công trong 25 giờ qua các lần kiểm tra. Bản sao trên cùng máy vẫn cần được chuyển sang nơi lưu riêng an toàn. Chạy `python scripts/test_backup.py` với PostgreSQL đã cài để thử khôi phục trên cơ sở dữ liệu tạm. Không xác nhận dữ liệu production từ kết quả này.
- Xem chỉ số lỗi tại `/ai/metrics` và chi phí tại `/ai/usage?days=30` trong mạng nội bộ. AI service ghi log JSON. GEMINI_DAILY_BUDGET_USD lớn hơn 0 bật cảnh báo chi phí, không chặn yêu cầu.

## Kiểm thử hồi quy

| Bộ kiểm thử | Kết quả trên máy phát triển |
|---|---|
| Maven verify | 258 unit và 74 tích hợp đạt, gồm PostgreSQL và Vault |
| AI service với MOCK_MODE=true | 536 đạt |
| Frontend | 276 đạt, lint và build đạt. Vite cảnh báo kích thước một số gói |
| Cấu hình production và TLS cục bộ | 11 đạt |
| Sao lưu | 2 đạt trên PostgreSQL 18 tạm và SQLite. Image sao lưu đã build, pg_dump 16.16 |

Chưa có chứng từ thật để nghiệm thu P3 và A3 trên dữ liệu doanh nghiệp. M1 và D6 còn chờ khóa. K1, SMTP và lịch sao lưu K5 cần xác nhận trên máy triển khai. Chưa có kết quả thử nghiệm của doanh nghiệp.
