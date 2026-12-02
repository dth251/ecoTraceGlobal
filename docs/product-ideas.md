# EcoTrace Global – Ý tưởng sản phẩm và hướng phát triển

> Cập nhật: 14/11/2026. Bản trực tuyến (có sơ đồ, bình luận): https://claude.ai/artifact/Po3YD2EACy9aeroQGTu5QU
> Danh sách task chi tiết: [task-backlog.md](./task-backlog.md)

## Tóm tắt

**EcoTrace biến xấp hóa đơn giấy của nhà máy thành giấy chứng nhận khí thải đáng tin cậy, giúp doanh nghiệp nhỏ Việt Nam giữ được khách hàng nước ngoài.**

Doanh nghiệp chụp hóa đơn điện, nhiên liệu, nguyên liệu, vận chuyển. AI đọc số liệu, hệ thống tính khí thải theo hệ số chuẩn, chia về từng sản phẩm và cấp **Hộ chiếu xanh số** có chữ ký điện tử và mã QR. Người mua quét QR để kiểm tra, mỗi con số đều truy ngược được về chứng từ gốc.

Khách hàng mục tiêu: doanh nghiệp vừa và nhỏ làm hàng xuất khẩu (dệt may, đồ gỗ, da giày, cơ khí) đang bị khách hàng châu Âu đòi số liệu carbon.

## Vấn đề

Doanh nghiệp nhỏ bị đòi số liệu khí thải nhưng chỉ có hóa đơn giấy, không có chuyên gia và không đủ tiền thuê tư vấn.

**Ví dụ:** chị Lan có xưởng may nhỏ ở Bình Dương, may áo xuất sang châu Âu. Khách hàng bên Đức yêu cầu: từ năm sau phải cho biết mỗi chiếc áo thải bao nhiêu CO2, có giấy tờ chứng minh, nếu không sẽ chuyển sang xưởng khác. Trong tay chị chỉ có hóa đơn tiền điện, tiền dầu, hóa đơn mua vải sợi và phiếu thuê xe chở hàng.

- **Không biết cách tính:** phải chọn hệ số đúng, quy đổi đơn vị, chia theo Scope 1-2-3, rồi chia về sản phẩm.
- **Tốn kém:** thuê công ty tư vấn mất hàng chục đến hàng trăm triệu đồng mỗi lần.
- **Khó được tin:** số liệu tự khai bằng Excel không kiểm chứng được, người mua không chắc có bị sửa hay không.

## Giải pháp

EcoTrace làm việc này trong 5 bước, người dùng chỉ cần chụp và xác nhận.

1. **Chụp hóa đơn.** AI đọc ra số liệu, ví dụ "tháng 3 dùng 75.280 kWh điện". Số nào AI không chắc, hoặc sai với kiểm tra tự động (giá thị trường, năm trên ký hiệu hóa đơn điện tử), sẽ được đánh dấu để người dùng xem lại. Có thể nhập hàng loạt bằng 5 mẫu Excel.
2. **Tính khí thải.** Số liệu nhân với hệ số chuẩn có nguồn rõ ràng (ví dụ 1 kWh điện ở Việt Nam khoảng 0,66 kg CO2), chia thành 3 nhóm:
   - **Scope 1:** đốt trực tiếp (dầu, gas).
   - **Scope 2:** điện mua vào.
   - **Scope 3:** nguyên liệu mua vào và thuê vận chuyển.
3. **Chia về từng sản phẩm.** Từ tổng khí thải của xưởng và sản lượng, hệ thống tính ra số kg CO2 trên mỗi sản phẩm hoặc mỗi tấn sản phẩm.
4. **Gợi ý cách giảm.** Ví dụ lắp điện mặt trời, đổi nhiên liệu, đổi phương thức vận chuyển, kèm mô phỏng mức giảm.
5. **Cấp Hộ chiếu xanh.** Giấy chứng nhận số được ký điện tử (ECDSA P-256) kèm QR. Người mua quét QR, thấy số liệu và biết giấy không bị sửa.

Nguyên tắc cốt lõi: **AI chỉ đọc chứng từ, mọi con số khí thải đều do code tính theo hệ số có nguồn**, nên kết quả kiểm toán được.

### Các màn hình theo luồng sử dụng

| Bước | Màn hình | Đường dẫn |
| --- | --- | --- |
| Trước đăng nhập | Trang chủ, Đăng ký, Đăng nhập | `/`, `/register`, `/login` |
| Công khai | Xác minh hộ chiếu (quét QR) | `/verify/:code` |
| 1. Khai báo | Onboarding: nhà máy, kỳ báo cáo, sản phẩm | `/onboarding` |
| 2. Đưa dữ liệu vào | Chứng từ (kèm trợ lý AI), màn hình nhập liệu, nhập Excel | `/documents`, `/documents/:id/entry`, `/imports` |
| 3. Xem kết quả | Hoạt động, Dashboard, Sản phẩm, Báo cáo | `/activities`, `/dashboard`, `/products`, `/reports` |
| 4. Tìm cách giảm | Tối ưu: thẻ gợi ý, mô phỏng kịch bản | `/optimizer` |
| 5. Cấp hộ chiếu | Kiểm tra điều kiện, cấp hộ chiếu, chi tiết | `/passports` |
| Cài đặt | Tổ chức, người dùng và vai trò, tùy chọn | `/settings` |

## Khách hàng và thị trường

Áp lực báo cáo carbon đến từ nhiều nguồn, và mỗi ngành chịu nguồn khác nhau. Các mốc thời gian dưới đây là gần đúng, cần đối chiếu nguồn chính thức trước khi dùng để gọi vốn.

| Nguồn áp lực | Ngành chịu ảnh hưởng | Đòi hỏi gì |
| --- | --- | --- |
| CBAM (thuế carbon biên giới của EU) | Sắt thép, nhôm, xi măng, phân bón, hydro, điện | Khai báo khí thải gắn trong sản phẩm nhập vào EU |
| Nhãn hàng đòi số liệu Scope 3 (do CSRD, cam kết SBTi) | Dệt may, đồ gỗ, da giày, điện tử | Số liệu khí thải của nhà máy và của từng sản phẩm |
| Hộ chiếu sản phẩm số (DPP) theo ESPR của EU | Dệt may đi đầu, dự kiến khoảng 2027–2028 | Dữ liệu vật liệu, nguồn gốc, carbon theo từng sản phẩm |
| Kiểm kê khí nhà kính bắt buộc và thị trường carbon Việt Nam | Cơ sở phát thải lớn trong danh sách của nhà nước | Báo cáo kiểm kê định kỳ theo mẫu của Bộ |

**Lưu ý:** dệt may và đồ gỗ hiện chưa nằm trong CBAM. Với nhóm này, nên kể câu chuyện "dữ liệu carbon cho chuỗi cung ứng xuất khẩu" thay vì "công cụ CBAM".

## Hiện trạng sản phẩm

Phần lõi "chứng từ → số liệu kiểm chứng được → hộ chiếu ký số" đã chạy được từ đầu đến cuối. Dự án gồm 3 phần:

| Phần | Công nghệ | Đã có |
| --- | --- | --- |
| AI đọc chứng từ | Python, FastAPI, Gemini | Đọc hóa đơn tiếng Việt, gán Scope và mã hệ số, kiểm tra xác định, xét 8 điều kiện cấp hộ chiếu, lưu lịch sử và phản hồi, bộ đánh giá độ chính xác |
| Backend | Java 21, Spring Boot 3.5, PostgreSQL, MinIO | Nhiều doanh nghiệp dùng chung, phân quyền, nhập Excel 5 mẫu, 5 bộ tính khí thải, phân bổ về sản phẩm, 6 quy tắc đề xuất, 5 kịch bản mô phỏng, ký hộ chiếu và trang xác minh công khai |
| Giao diện web | React 18, TypeScript, Tailwind, three.js | Dashboard, chứng từ kèm trợ lý AI, hoạt động, sản phẩm, đề xuất, hộ chiếu, báo cáo, song ngữ Việt và Anh |

Kết quả đánh giá AI gần nhất trên bộ chứng từ giả lập: đúng 100% ở hầu hết các trường, riêng số lượng đạt 91,7% do nhầm dấu phân cách hàng nghìn kiểu Việt Nam. Cả hai lỗi đều đã được hệ thống gắn cờ cần xem lại.

Còn thiếu: kho hệ số mới có 8 hệ số mẫu, AI chưa tách nhiều dòng hàng trên một hóa đơn, và tỷ lệ giảm trong gợi ý còn là giả định.

## Điểm khác biệt

EcoTrace kết hợp **AI đọc nhanh** với **số liệu kiểm chứng được**, điều mà các công cụ tự khai bằng Excel hoặc chỉ dùng AI đều thiếu.

- **Đọc chứng từ tiếng Việt:** hiểu hóa đơn EVN, hóa đơn điện tử, đơn vị và cách viết số của Việt Nam, điểm yếu của các nền tảng nước ngoài.
- **Không tin mù vào AI:** kiểm tra xác định bắt lỗi đọc sai (đơn giá ngoài khoảng thị trường, năm trong ký hiệu hóa đơn lệch ngày lập, đơn vị không khớp hệ số).
- **Truy vết:** mỗi con số bấm vào được để xem chứng từ gốc, hệ số và phiên bản phương pháp.
- **Hộ chiếu chống làm giả:** chữ ký số ECDSA, sửa một con số là trang xác minh báo sai ngay.
- **Giá hợp với doanh nghiệp nhỏ:** gần như tự động, không cần chuyên gia ESG.

## Mô hình kinh doanh

Hướng đề xuất: **nhãn hàng trả tiền để thu dữ liệu carbon từ nhà cung cấp**, nhà máy dùng miễn phí hoặc giá rẻ. Một nhà máy nhập liệu một lần rồi chia sẻ cho nhiều người mua, tạo hiệu ứng mạng lưới.

| Hướng | Ai trả tiền | Phù hợp với code hiện tại | Rủi ro chính |
| --- | --- | --- | --- |
| Nền tảng dữ liệu carbon cho nhà cung cấp | Nhãn hàng, văn phòng sourcing | Rất cao | Cạnh tranh với Higg FEM, Carbonfact |
| Công cụ cho công ty kế toán và tư vấn | Công ty kế toán, bán lại cho doanh nghiệp | Cao, ít việc thêm nhất | Phụ thuộc kênh đối tác |
| Hộ chiếu sản phẩm số (DPP) cho EU | Nhà sản xuất, theo số mã sản phẩm | Trung bình | Chuẩn EU chưa chốt |
| Hồ sơ tín dụng xanh | Ngân hàng | Trung bình | Bán cho ngân hàng rất chậm |
| Kiểm kê bắt buộc trong nước | Doanh nghiệp phát thải lớn | Thấp | Chu kỳ bán dài, đối thủ là tư vấn truyền thống |

Bước đầu: chọn một ngành (dệt may hoặc đồ gỗ), một khu vực (Bình Dương, Đồng Nai) và 1–2 nhãn hàng thí điểm với 20–30 nhà máy của họ.

## Hướng phát triển

Hướng dài hạn: mở rộng từ công cụ carbon thành **EcoTrade, bộ hồ sơ tuân thủ cho doanh nghiệp xuất khẩu**: tải chứng từ một lần, sinh ra nhiều loại hồ sơ.

### Tái dùng phần lõi cho lĩnh vực khác

| Hướng | Tái dùng gì | Tiền khách hàng thấy được |
| --- | --- | --- |
| Hồ sơ xuất xứ C/O và ưu đãi thuế FTA (EVFTA, CPTPP) | AI đọc hóa đơn, phân bổ về sản phẩm, bộ tính, ký số, mô phỏng | Rất rõ: tiền thuế tiết kiệm |
| Truy xuất nguồn gốc theo EUDR (cà phê, cao su, gỗ, ca cao) | AI đọc phiếu thu mua, chuỗi truy vết, QR theo lô | Rõ: không có hồ sơ thì không bán được vào EU |
| Báo cáo EPR bao bì | AI đọc hóa đơn, bộ tính, phân bổ | Vừa: nghĩa vụ pháp lý |
| Kiểm toán hóa đơn điện, giới thiệu khách cho điện mặt trời | Đọc hóa đơn điện, quy tắc và kịch bản điện mặt trời | Rõ: tiền điện |

### Cải tiến module AI

1. Sửa lỗi đọc số có dấu phân cách hàng nghìn kiểu Việt Nam, đối chiếu chéo với tổng tiền chia đơn giá.
2. Tách nhiều dòng hàng trên một hóa đơn, mỗi dòng một mã hệ số.
3. Đưa bộ đánh giá độ chính xác vào CI để chặn prompt làm giảm độ chính xác.
4. Dùng phản hồi của kiểm toán viên làm ví dụ mẫu, ghi nhớ bố cục hóa đơn của từng nhà cung cấp.
5. Trợ lý hỏi đáp trên dữ liệu doanh nghiệp, trả lời kèm trích dẫn chứng từ gốc.

### Module AI nâng cao

| Module | Giải quyết vấn đề gì | Kỹ thuật chính | Ưu tiên cho startup |
| --- | --- | --- | --- |
| **B. Đối chiếu chéo, cân bằng vật chất** | Bắt số liệu sai mà từng hóa đơn riêng lẻ không lộ ra | Agent nhiều bước, ràng buộc vật lý | Làm ngay: lõi sản phẩm |
| **A. Độ tin cậy có bảo đảm** | Biết số nào tự duyệt được, số nào cần người xem | Conformal prediction, hiệu chỉnh xác suất | Làm ngay: đi kèm B |
| **D. Lập kế hoạch giảm phát thải tối ưu** | Chọn tổ hợp giải pháp tốt nhất trong ngân sách | MILP (OR-Tools), đường cong MACC | Làm ngay: công cụ bán hàng |
| E. Ước tính khi thiếu dữ liệu | Thiếu hóa đơn hoặc dữ liệu nhà cung cấp | Mô hình ước tính, Monte Carlo | Sau khi có khách |
| H. So sánh ngành bảo mật | Benchmark mà không lộ số liệu từng nhà máy | Differential privacy | Khi có trên 30 nhà máy |
| C. Model đọc chứng từ riêng | Bớt phụ thuộc Gemini, chạy nội bộ | Fine-tune Qwen2-VL, Donut | Khi chi phí Gemini đáng kể |
| G. Cây Merkle, zero-knowledge proof | Chứng minh mà không lộ hóa đơn | Merkle tree, ZK (Circom, Noir) | Merkle làm sớm; ZK để sau |
| F. Phát hiện ảnh hóa đơn bị sửa | Làm giả bằng Photoshop | ELA, phát hiện vùng sao chép, CNN | Không ưu tiên |

### Module gắn vào bước nào

| Bước | Module và tính năng thêm vào |
| --- | --- |
| 1. Khai báo ban đầu | Chọn ngành, khai báo định mức (phục vụ B, D) |
| 2. Đưa dữ liệu vào | Đọc XML hóa đơn điện tử, tách nhiều dòng, tô khung vị trí số, A (xanh/vàng), học từ phản hồi, phát hiện trùng hoặc bị sửa, đọc Excel tự do |
| 3. Xem kết quả | B (thẻ "Kiểm tra hồ sơ"), phát hiện bất thường, E, dự báo và mục tiêu, viết báo cáo, H, trợ lý hỏi đáp |
| 4. Tìm cách giảm | D (kế hoạch theo ngân sách, MACC), gợi ý có định lượng, mô hình 3D |
| 5. Cấp hộ chiếu | B (thêm điều kiện cấp), G (cây Merkle), phiên bản và thu hồi |
| Trang xác minh QR | G (kiểm tra một hóa đơn), thống kê lượt quét |
| Màn hình mới cho đối tác | Cổng nhãn hàng, đọc phản hồi nhà cung cấp, vai trò kiểm toán viên |

### Lộ trình

| Giai đoạn | Thời gian | Nội dung |
| --- | --- | --- |
| 1. Sẵn sàng thí điểm | 4–6 tuần | Mở rộng kho hệ số, sửa lỗi đọc số, tách nhiều dòng hàng, báo cáo PDF và Excel |
| 2. Tài khoản đối tác | 4–6 tuần | Đối tác quản lý nhiều nhà máy, mời và đồng ý chia sẻ, dashboard cho đối tác |
| 3. Hiệu ứng mạng lưới | Sau thí điểm | Một hộ chiếu chia sẻ cho nhiều người mua, API cho đối tác, bổ sung trường DPP |
| 4. Mở rộng EcoTrade | Dài hạn | Hồ sơ xuất xứ FTA, EUDR, EPR bao bì, tín dụng xanh, trợ lý hỏi đáp AI |

Giai đoạn 1 và 2 đủ để bắt đầu thí điểm; giai đoạn 2 dùng chung cho cả hướng nhãn hàng và hướng công ty kế toán.

## Tính năng demo nổi bật

Nên ưu tiên tính năng 1 kết hợp phần "thử gian lận" của tính năng 2, vì chúng dựa nhiều nhất vào code AI đã có.

| Tính năng | Người xem thấy gì | Cần thêm | Ước lượng |
| --- | --- | --- | --- |
| 1. Chụp hóa đơn, 10 giây ra hộ chiếu | Giám khảo quét QR, chụp hóa đơn bằng điện thoại; màn hình lớn tô khung từng số trên ảnh, CO2e và điểm hộ chiếu cập nhật trực tiếp | Trang upload trên điện thoại, đẩy kết quả thời gian thực, AI trả tọa độ khung | 4–6 ngày |
| 2. Hộ chiếu không thể làm giả | Sửa một số thì trang xác minh báo đỏ; đưa hóa đơn bị chỉnh sửa vào thì AI chỉ ra chỗ sai | Giao diện giải thích lỗi, cây Merkle để chứng minh từng hóa đơn mà không lộ hóa đơn khác | 3–5 ngày |
| 3. Bản sao số 3D của nhà máy | Kéo thanh trượt "lắp điện mặt trời", tấm pin mọc trên mái, hiện tấn CO2 giảm, tiền tiết kiệm, số năm hoàn vốn | Mô hình 3D nối với bộ mô phỏng kịch bản có sẵn | 5–7 ngày |

**Kịch bản demo 3 phút**

1. (30 giây) Vấn đề: nhà máy bị khách châu Âu đòi số liệu carbon nhưng chỉ có xấp hóa đơn.
2. (60 giây) Giám khảo chụp hóa đơn, AI tô khung từng số, hộ chiếu cập nhật trực tiếp.
3. (45 giây) Thử sửa số hoặc đưa hóa đơn giả vào, hệ thống bắt được ngay.
4. (45 giây) Kéo thanh trượt trên mô hình 3D, kết bằng việc quét QR hộ chiếu.

## Tính năng có thể bổ sung

Nên làm trước 5 việc: khóa sổ kỳ báo cáo, tự kéo hóa đơn điện tử dạng XML, phiên bản và thu hồi hộ chiếu, tính khí rò rỉ từ điều hòa và kho lạnh, vai trò kiểm toán viên kèm gói bằng chứng. Độ khó ước lượng dựa trên code hiện có.

| Phần | Tính năng | Lợi ích | Độ khó |
| --- | --- | --- | --- |
| Tính toán | **Khí rò rỉ từ điều hòa, kho lạnh** (Scope 1, môi chất lạnh R32, R410A) | Bù chỗ thiếu: hiện Scope 1 mới tính đốt nhiên liệu | Dễ: thêm một bộ tính cạnh 5 bộ tính có sẵn |
| Tính toán | **Khóa sổ kỳ báo cáo**, so sánh cùng kỳ năm trước | Số đã nộp không bị sửa ngầm, thấy xu hướng | Dễ: đã có `PeriodStatus` |
| Tính toán | Hệ số riêng của từng nhà cung cấp | Tăng tỷ lệ dữ liệu thực tế cho hộ chiếu | Vừa |
| Tính toán | Thêm nhóm Scope 3: chất thải, nhân viên đi lại, công tác | Báo cáo đầy đủ hơn theo GHG Protocol | Vừa |
| Tính toán | Mục tiêu giảm phát thải và cảnh báo khi đi chệch | Doanh nghiệp có đích đến rõ ràng | Vừa |
| Nhập liệu | **Tự kéo hóa đơn điện tử dạng XML** từ phần mềm hóa đơn hoặc email | Gần như không phải chụp, không còn lỗi đọc ảnh | Vừa |
| Nhập liệu | Nhắc thiếu chứng từ qua email hoặc Zalo | Dữ liệu đủ kỳ, ít trượt điều kiện cấp hộ chiếu | Dễ: đã có `SchedulingConfig` |
| Nhập liệu | Đọc nhiều hóa đơn trong một file PDF scan | Đúng thói quen của kế toán | Vừa |
| Nhập liệu | App chụp hóa đơn (PWA) dùng được khi mất mạng | Chụp ngay tại kho, đồng bộ sau | Vừa |
| Hộ chiếu | **Phiên bản, thu hồi, hết hạn hộ chiếu** | QR cũ báo "đã có bản mới", tránh lạm dụng | Dễ đến Vừa |
| Hộ chiếu | Thống kê lượt quét QR theo nước và thời gian | Biết khách nào đang kiểm tra, phát hiện QR bị sao chép | Dễ |
| Hộ chiếu | Trang hồ sơ công khai của doanh nghiệp | Gửi khách mới như trang giới thiệu năng lực xanh | Dễ |
| Hộ chiếu | Xuất theo mẫu người mua cần (mẫu CBAM, bảng hỏi của nhãn hàng) | Không phải chép tay số liệu | Vừa |
| Kiểm toán | **Vai trò kiểm toán viên bên ngoài** (chỉ xem và ghi chú) | Đơn vị thẩm định làm việc ngay trên hệ thống | Vừa: thêm vào `Role` |
| Kiểm toán | **Xuất gói bằng chứng** (chứng từ, hệ số, nhật ký thay đổi) | Đưa thẳng cho đơn vị thẩm định | Dễ: đã có `AuditLog` |
| Kiểm toán | Bình luận trên từng chứng từ, luồng duyệt | Rõ ai đã xác nhận số nào | Vừa |
| Báo cáo | So sánh giữa các nhà máy cùng doanh nghiệp | Biết nhà máy nào tiêu tốn nhất | Dễ |
| Báo cáo | Cường độ phát thải theo doanh thu và sản lượng | Con số người mua và ngân hàng hay hỏi | Dễ |
| Báo cáo | Báo cáo phát triển bền vững song ngữ, AI viết nhận xét từ số đã tính | Có ngay báo cáo để gửi khách | Vừa |

## Việc cần làm để chạy thật

Dự án hiện là bản demo chạy được từ đầu đến cuối; để có người trả tiền cần thêm các việc dưới đây. Phần kỹ thuật là những điểm thấy trực tiếp trong code.

**Kỹ thuật**

- [ ] Bật HTTPS: cấu hình Nginx production mới nghe cổng 80
- [ ] Bỏ giá trị bí mật mặc định của `JWT_SECRET`, `S3_SECRET_KEY`: thiếu biến môi trường thì ứng dụng phải dừng
- [ ] Chuyển khóa ký hộ chiếu từ file sang dịch vụ quản lý khóa (KMS), có quy trình đổi khóa
- [ ] Thêm quên mật khẩu, xác thực email, đăng nhập 2 lớp cho chủ doanh nghiệp
- [ ] Sao lưu cơ sở dữ liệu, giám sát lỗi, ghi log, theo dõi chi phí gọi Gemini cho mỗi chứng từ
- [ ] Tăng test cho phần tính toán và ký hộ chiếu

**Kinh doanh và pháp lý**

- [ ] Thanh toán và gói cước (lúc đầu có thể thu thủ công qua hợp đồng)
- [ ] Điều khoản sử dụng, chính sách bảo mật theo Nghị định 13/2023 về bảo vệ dữ liệu cá nhân
- [ ] Ghi rõ hộ chiếu là kết quả tự kiểm kê, chưa phải chứng nhận của bên thẩm định độc lập
- [ ] Thành lập công ty, kiểm tra và đăng ký nhãn hiệu "EcoTrace"
- [ ] Bổ sung người hiểu ESG hoặc kiểm kê khí nhà kính và người lo bán hàng
- [ ] Chuẩn bị pitch deck và số liệu thí điểm để nộp vườn ươm hoặc cuộc thi

**Kế hoạch 90 ngày**

| Thời gian | Việc chính | Kết quả cần có |
| --- | --- | --- |
| Tháng 1 | Phỏng vấn khách hàng, chọn ngành, mở rộng kho hệ số, sửa lỗi AI | Biết rõ ai trả tiền; 2–3 doanh nghiệp đồng ý thí điểm |
| Tháng 2 | Triển khai thật (HTTPS, khóa an toàn, sao lưu, quên mật khẩu), chạy thí điểm với dữ liệu thật | Doanh nghiệp đầu tiên có hộ chiếu từ dữ liệu thật |
| Tháng 3 | Sửa theo phản hồi, làm báo cáo theo mẫu người mua, thử thu phí | Khách hàng trả tiền đầu tiên, hoặc biết rõ vì sao chưa |

## Rủi ro và việc cần kiểm chứng

Rủi ro lớn nhất là chưa biết chắc ai sẽ trả tiền, nên cần hỏi khách hàng trước khi viết thêm code.

- **Thị trường:** dệt may và đồ gỗ chưa thuộc CBAM; các mốc ESPR, EUDR đã từng bị lùi.
- **Đối thủ:** Higg FEM, Sustainabill, Carbonfact và các công ty tư vấn trong nước.
- **Dữ liệu hệ số:** kho hệ số còn mỏng, cần nguồn chính thức và cập nhật hằng năm.
- **Độ chính xác AI:** mới đánh giá trên chứng từ giả lập, chưa thử trên chứng từ thật.

**Việc cần làm tiếp**

- [ ] Đối chiếu lại các mốc CBAM, ESPR, EUDR và quy định kiểm kê trong nước với nguồn chính thức
- [ ] Phỏng vấn khoảng 10 nhà máy và 3–5 người làm sourcing hoặc ESG ở nhãn hàng
- [ ] Chọn một ngành và một kiểu khách hàng trả tiền
- [ ] Thử AI trên chứng từ thật của 2–3 nhà máy
