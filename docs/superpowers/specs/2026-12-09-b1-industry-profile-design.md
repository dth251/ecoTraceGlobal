# B1 — Khai báo ngành và định mức trong Onboarding và Cài đặt

Ngày: 09/12/2026. Trạng thái: bố cục prototype đã được duyệt; tài liệu thiết kế được người dùng duyệt trong chat ngày 10/12/2026.

## Mục tiêu và quyết định đã thống nhất

Giúp doanh nghiệp mới khai báo ngành khi bắt đầu và doanh nghiệp hiện hữu cập nhật định mức khi có số liệu riêng. Thông tin là của toàn doanh nghiệp, không phải từng nhà máy hoặc từng kỳ. Dùng một biểu mẫu cho hai nơi để tránh khác nhau về kiểm tra dữ liệu và cách lưu.

Người dùng chọn phương án Onboarding + Cài đặt, giữ bốn ngành, ưu tiên Dệt may; hai định mức điện kWh/tấn và hao hụt nguyên liệu % không bắt buộc. Bố cục prototype được duyệt trong chat ngày 09/12/2026. Main tại `D:/Nam_4/ecoTraceGlobal`, commit kiểm tra `6f24657`, có tài liệu P1 chốt kéo sợi và dệt vải. Quyết định trước đây về điện lực đã được thay bằng phạm vi dệt may đã trình bày và chấp thuận trong lượt brainstorming này.

## Các phương án đã cân nhắc

1. Chỉ bổ sung bước Onboarding: ít thay đổi nhưng không đáp ứng việc khai báo bổ sung hoặc chỉnh sửa cho doanh nghiệp hiện hữu.
2. Onboarding + Cài đặt, dùng chung biểu mẫu: thêm một điểm truy cập nhưng đáp ứng cả hai nhóm; người dùng đã chọn phương án này.

## Phạm vi giao diện

### Onboarding

Thứ tự bốn bước: Ngành & định mức → Nhà máy → Sản phẩm → Kỳ báo cáo. Bước B1 đọc hồ sơ đã lưu trước khi cho sửa. Chỉ chọn sẵn TEXTILE khi hồ sơ chưa có ngành; không tự lưu và không ghi đè ngành hiện hữu.

Nút “Lưu & tiếp tục” gửi hồ sơ; chỉ chuyển bước khi PUT thành công. Khi quay lại B1, điền lại dữ liệu đã lưu, không tạo thêm nhà máy/sản phẩm do bước B1. Không mở rộng thành sửa toàn bộ cơ chế quay lui/tạo mới của wizard trong task này.

Route Onboarding hiện dùng `RequireRole min="OWNER"`; giữ giới hạn này, không mở toàn bộ wizard tạo nhà máy/sản phẩm cho EDITOR trong B1. EDITOR cập nhật B1 qua Cài đặt. SYSTEM_ADMIN vượt qua guard thứ bậc hiện có nhưng không có quyền PUT hồ sơ ngành: nếu tới bước B1 thì chỉ xem, không có nút ghi/chuyển tiếp, có hướng dẫn liên hệ OWNER/EDITOR và đường về Dashboard. VIEWER xem B1 qua Cài đặt. Không biến onboarding thành bước bắt buộc chặn mọi tài khoản cũ.

### Cài đặt

Thêm tab riêng “Ngành & định mức”, dùng chung biểu mẫu, nút “Lưu thay đổi”. Tab này hiển thị cho người dùng doanh nghiệp được xác thực, kể cả VIEWER; các tab Doanh nghiệp và Người dùng đang giới hạn quyền vẫn giữ giới hạn đó. Không đặt B1 trong OrganizationTab vốn chỉ OWNER nhìn thấy.

Theo hợp đồng PUT hiện tại, chỉ OWNER và EDITOR được sửa; VIEWER và SYSTEM_ADMIN chỉ xem nếu có tenant hợp lệ, không dùng riêng `canEdit` theo thứ bậc vì SYSTEM_ADMIN không nằm trong danh sách ghi của endpoint. Không thay đổi quyền backend trong B1.

### Biểu mẫu chung

- Dropdown: Dệt may (TEXTILE), Thép/nhôm (STEEL), Đồ gỗ (FURNITURE), Khác (OTHER).
- Hai ô số: Điện tiêu thụ (kWh/tấn sản phẩm), Hao hụt nguyên liệu (%); không tự điền định mức mặc định thành định mức tự khai.
- Hiển thị giải thích “Để trống nếu chưa biết, hệ thống dùng định mức ngành nếu có”. OTHER có thể không có mặc định; khi thiếu, kiểm tra liên quan có thể bị bỏ qua, không gọi là đã đạt.
- Điện >= 0; hao hụt >= 0 và < 100; từ chối số không hữu hạn, âm và dữ liệu không hợp lệ. Zero là giá trị hợp lệ, khác với rỗng. Khi triển khai phải đối chiếu giới hạn numeric(18,6), không âm thầm làm tròn giá trị vượt độ chính xác.
- Nhắc sản phẩm dùng tấn hoặc kg để phân bổ phát thải và cấp hộ chiếu.
- Trong Cài đặt, giải thích xóa định mức rồi lưu sẽ quay về mặc định ngành nếu có; đổi ngành/định mức ảnh hưởng lần chạy đối chiếu tiếp theo. Không tự tính lại phát thải, thay đổi hộ chiếu đã ký hoặc tự chạy đối chiếu khi bấm lưu.
- Nội dung VI/EN qua cơ chế dịch hiện có, nhãn liên kết ô nhập, bàn phím truy cập được, bố cục một cột trên mobile, trạng thái thông báo đọc được bằng công nghệ hỗ trợ.

## Định mức gợi ý và giới hạn API hiện tại

`GET /reconciliation/norms` trả định mức **đang áp dụng**, đã gộp số tự khai và mặc định cho ngành đã lưu. Không phải danh mục mặc định cho mọi ngành và không có tham số preview ngành.

Quyết định của người thiết kế để giữ phạm vi B1 ở frontend:

- Không thêm hoặc đổi API để preview; không hardcode các số đề xuất trong tài liệu thành dữ liệu áp dụng.
- Hiển thị dữ liệu API bằng nhãn “Định mức đang áp dụng”, phân biệt origin ORGANIZATION / INDUSTRY_DEFAULT. Với mặc định, hiện min–max, đơn vị, source và nhãn “Giả định” khi assumption=true. Với số tự khai, hiện giá trị đang áp dụng và nguồn/ghi chú được trả về, tránh gọi khoảng dung sai của nó là khoảng tham khảo ngành.
- Chỉ hiển thị kết quả khi industry của kết quả khớp ngành đang chọn. Khi đổi ngành chưa lưu, ẩn số cũ, thông báo lưu để xem định mức áp dụng. Khi sửa hoặc xóa ô nhưng chưa lưu, nhắc rằng phần áp dụng vẫn phản ánh lần lưu trước.
- Sau PUT thành công, cập nhật hồ sơ từ response rồi refetch định mức. Onboarding có thể chuyển bước ngay khi PUT thành công; không chặn chuyển bước chỉ vì GET định mức lỗi. Trong Cài đặt, PUT thành công và GET lỗi phải hiện “Đã lưu; chưa tải được định mức” kèm thử lại, không báo lưu thất bại.
- Lỗi tải gợi ý không chặn lưu dữ liệu hợp lệ; lỗi tải hồ sơ thì không hiển thị form có thể ghi với giá trị mặc định trống, tránh xóa nhầm số đã có.

Migration hiện tại trên main đến V13; V10 vẫn là định mức TEXTILE giả định rộng (điện 500–5.000 kWh/tấn, hao hụt 5–25%). Các số mới trong `docs/du-lieu-det-may.md` chưa được nhập DB. B1 dùng dữ liệu backend thực tế; không bao gồm công việc tìm nguồn/nhập định mức của Thắng. Nhánh G2–G4 đã dùng V14; không tạo migration B1.

## Hợp đồng dữ liệu và luồng lưu

- GET `/organizations/me/industry-profile`: `{industry: Industry|null, norms: [{metric,value,unit,note}]}`.
- PUT cùng đường dẫn: `{industry, norms:[{metric,value,note}]}`. Đây là thay thế toàn bộ danh sách; metric bị bỏ khỏi request sẽ bị xóa override.
- Ô rỗng không gửi metric; giữ số 0. Khi sửa giá trị có sẵn, bảo toàn note của metric đó vì B1 chưa thêm ô ghi chú. Chỉ xóa note cùng override khi người dùng xóa định mức. Gửi đủ cả hai metric không rỗng trong mỗi lần lưu.
- Giữ các ô đang nhập khi lỗi ghi, không chuyển bước/hiện thành công trước khi server xác nhận. Khóa nút trong lúc ghi, ngăn gửi lặp. Sau lưu thành công cập nhật trạng thái sạch từ response.
- Không autosave khi đổi dropdown hoặc gõ số. Khi đổi ngành, giữ các giá trị tự khai đang nhập và nhắc kiểm tra lại sự phù hợp; không tự xóa số doanh nghiệp.
- Dùng api client và TanStack Query sẵn có; key hồ sơ và định mức phải tách theo tenant. Bỏ kết quả cũ khi đổi tenant/phiên đăng nhập; refetch nền không đè draft đang sửa. Invalidate các query đối chiếu hiện hữu nếu có, không tự thêm B8.
- Với bản đầu, dữ liệu chỉ lưu qua nút, không có lưu draft localStorage hoặc cơ chế giải quyết sửa đồng thời. Khi tải lại/rời trang trước lưu, draft có thể mất; UI nêu rõ thay đổi chưa lưu. Không khẳng định phát hiện xung đột vì API không có version/ETag.

## Tái sử dụng và giới hạn phạm vi

Dùng Input/Select/Button/Card/Tabs, usePermission và API client hiện có khi phù hợp. Một component biểu mẫu; wrapper Onboarding và tab Cài đặt điều phối nút/callback. Không thêm thư viện, wizard engine, form engine, endpoint hoặc bảng dữ liệu mới.

Không tách TEXTILE thành các khâu; không mở rộng ngành điện lực, B8/D2, cập nhật kho hệ số, thay đổi cơ chế phân bổ hay phát hành hộ chiếu. Không tự điền số chưa có nguồn hoặc trình bày giả định như số đo của doanh nghiệp.

## Nền code để triển khai

Tài liệu ở worktree `codex/k2-k1-g1` (HEAD trước tài liệu eb013b0), còn main mới được kéo ở checkout D:. Trước triển khai, đối chiếu/tích hợp main vào nhánh làm việc theo cách giữ nguyên các commit K1/K2/G1/G2–G4 và các sửa Docker chưa commit của người dùng ở D:. Không reset hoặc ghi đè checkout D:, không tự merge nhánh tính năng vào main/push. Đọc lại AGENTS.md và yêu cầu hiện hành nếu xuất hiện khi tích hợp.

## Tiêu chí kiểm chứng

1. Tài khoản mới được chọn TEXTILE khi chưa có ngành, lưu rỗng cả hai ô vẫn sang bước Nhà máy; tải lại đọc đúng hồ sơ.
2. Tài khoản cũ có ngành/zero/định mức/note được đọc và giữ đúng; lưu chỉnh sửa qua Cài đặt và xem lại trong B1 cho cùng kết quả.
3. Xóa một override chỉ loại metric đó, metric còn lại và note giữ nguyên; lấy lại mặc định từ backend, không tự điền số vào input.
4. Đổi ngành không hiện nhầm gợi ý cũ; phân biệt đang áp dụng và draft; OTHER không có mặc định được giải thích rõ.
5. Chặn giá trị không hợp lệ; lỗi GET hồ sơ/PUT/GET gợi ý, quyền 403 và gửi lặp có phản hồi đúng, dữ liệu nhập không mất sau lỗi PUT.
6. OWNER/EDITOR ghi được, VIEWER và SYSTEM_ADMIN không có thao tác ghi; không mở rộng quyền các tab khác. Xác minh quyền HTTP theo backend hiện có khi kiểm tra tích hợp.
7. Không rò dữ liệu tenant, không để response/refetch cũ đè draft; giao diện VI/EN và mobile sử dụng được.
8. Chạy lint/build, kiểm tra component hành vi và một luồng trình duyệt cho Onboarding + Cài đặt; đối chiếu lưu/tải lại với backend thật, ghi rõ nếu dữ liệu kiểm tra được mock.

## Quyết định còn lại cho người triển khai

Tên file, vị trí component chung, query key cụ thể, thông báo lỗi dịch và kiểm tra tương ứng theo mẫu repo. Không được đổi phạm vi đã thống nhất. Bố cục prototype là tham chiếu để phản hồi, không phải mã sản phẩm; nhãn mô phỏng và bộ chọn vai trò không được đưa vào ứng dụng thật.

Builder check: reviewer độc lập xác nhận không còn câu hỏi quan trọng trước khi lập kế hoạch. Đối chiếu route sau review làm rõ việc giữ guard OWNER cho Onboarding; không mở thêm quyền wizard.
