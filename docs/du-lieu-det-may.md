# Dữ liệu ngành dệt may: hệ số, định mức, giá giải pháp

> Người làm: Thạch (tìm nguồn). Ngày 07/12/2026. Dùng cho P2, B1, D1, D2 sau khi chốt ngành ở [p1-chon-nganh.md](./p1-chon-nganh.md).
> Phần dữ liệu của Thắng được triển khai trong [migration V15](../backend/src/main/resources/db/migration/V15__textile_pilot_factors_and_options.sql) ngày 13/12/2026. Các bảng đề xuất bên dưới ghi lại đầu vào ngày 07/12.

**Đọc trước khi dùng.** Cột "Độ tin cậy" cho biết số lấy từ đâu:

- **Chính thức:** văn bản của cơ quan nhà nước. Dùng được ngay.
- **Nghiên cứu:** bài báo khoa học hoặc báo cáo của tổ chức. Dùng được, ghi nguồn.
- **Nhà cung cấp:** bảng giá hoặc blog bán hàng. Chỉ dùng cho demo, vẫn để `is_assumption = TRUE` đến khi có báo giá thật.

## 1. Hệ số phát thải (P2)

| Mã | Giá trị đề xuất | Hiện trong code | Độ tin cậy | Nguồn và ghi chú |
| --- | --- | --- | --- | --- |
| Lưới điện Việt Nam 2024 | **0,6187 kgCO2e/kWh** | 0,6592 (V7, là hệ số năm 2023) | Chính thức | Công văn 11232/BNNMT-BĐKH ngày 30/09/2026 (một số trang ghi 1232, cần xem bản gốc). Giảm 6,14% so với 2023. Thêm dòng mới, **không sửa V7**; hệ số 2023 vẫn đúng cho kỳ 2023 |
| `MAT_COTTON` (bông xơ) | 2,1 kgCO2e/kg | Chưa có | Nghiên cứu (qua nguồn thứ cấp) | Trung vị Textile Exchange / Higg MSI cho bông thường (bông hữu cơ 1,6). Một nguồn khác cho 1,96. Cần mở báo cáo Material Change Insights để trích dẫn gốc |
| `MAT_COTTON_YARN` (sợi bông) | Khoảng 4,2 kgCO2e/kg | Chưa có | Tự tính, cần đối chiếu | = bông xơ 2,1 + điện kéo sợi khoảng 3,4 kWh/kg × 0,6187. Chỉ là ước tính cho demo |
| `MAT_POLYESTER` (xơ polyester nguyên sinh) | Giữ 5,5 kgCO2e/kg | 5,5 | Nghiên cứu | Các nguồn dao động 3,1 (ecoinvent 3.11) đến 9,5. 5,5 nằm trong khoảng; ghi rõ khoảng trong cột nguồn |
| `MAT_POLYESTER_RECYCLED` | 1,1 kgCO2e/kg | Chưa có | Nghiên cứu | Khoảng 0,68–1,56 (EF 3.1); nguồn khác cho 2–3 |

Nhiên liệu đốt lò hơi (than, dầu DO/FO, LPG) đã có hệ số IPCC trong kho; ngành dệt nhuộm dùng lò hơi than nhiều, nên kiểm tra kho đã có than cám chưa.

## 2. Định mức cho Onboarding và kiểm tra đối chiếu (B1, B4)

Hiện V10 có một dòng `TEXTILE` chung (điện 500–5.000 kWh/t, hao hụt 5–25%). Khoảng này quá rộng nên kiểm tra B4 gần như không bao giờ báo lỗi. Đề xuất thay bằng số của khâu **kéo sợi** (ngành thí điểm):

| Chỉ số | Min | Điển hình | Max | Độ tin cậy | Nguồn |
| --- | --- | --- | --- | --- | --- |
| `ELECTRICITY_KWH_PER_T` (kéo sợi) | 3.000 | 3.500 | 4.500 | Nghiên cứu | Đo thực tế nhà máy sợi bông 3,24–3,47 kWh/kg; báo cáo Ấn Độ 3–3,5 kWh/kg; sợi mảnh và máy cũ cao hơn |
| `MATERIAL_LOSS_PCT` (kéo sợi) | 8 | 12 | 30 | Nghiên cứu | Sợi chải thô thu hồi 85–90% (hao 10–15%); sợi chải kỹ hao thêm 13–22% ở máy chải kỹ |

Số tham khảo cho các khâu khác, dùng khi mở rộng:

| Khâu | Điện (kWh/t) | Hao hụt | Nguồn |
| --- | --- | --- | --- |
| Dệt vải | 1.600–3.100 | – | Nhà máy dệt 1,58–2,24 kWh/kg; báo cáo Ấn Độ 2,9–3,1 kWh/kg |
| Nhuộm hoàn tất | 200–400 điện, cộng 10–23 MJ/kg nhiệt | – | VNEEC 0,2–0,4 kWh/kg vải; báo cáo Ấn Độ cho phần nhiệt |
| May mặc | Chưa có nguồn theo tấn | 10–20% hao hụt cắt | Lectra 10–20%; khảo sát 7 nhà máy ở Bangladesh trung bình 20,1% |

Nếu muốn giữ cả 4 khâu, Thắng cần tách `TEXTILE` thành mã con (ví dụ `TEXTILE_SPINNING`, `TEXTILE_WEAVING`, `TEXTILE_DYEING`, `TEXTILE_GARMENT`). Việc này đổi enum `Industry` và hợp đồng API, nên để sau buổi thí điểm.

## 3. Giá giải pháp giảm phát thải (D1)

Tính lại với hệ số lưới 0,6187 và giá điện sản xuất cấp 22 kV giờ bình thường **1.833 đ/kWh** (Quyết định 1279/QĐ-BCT, từ 10/05/2025). Có tin giá điện điều chỉnh từ 01/11/2026 (Quyết định 2892/QĐ-BCT) nhưng chưa đọc được bảng chi tiết cho cấp 22 kV, cần kiểm tra lại.

| Mã | Đầu tư / đơn vị | Tiết kiệm / năm | Giảm CO2 / năm | V11 hiện tại | Độ tin cậy | Ghi chú |
| --- | --- | --- | --- | --- | --- | --- |
| `SOLAR_ROOFTOP` (kWp) | 9.500.000 đ | 2.383.000 đ | 804 kg | 12 triệu, 2,6 triệu, 857 kg | Nhà cung cấp | Báo giá 2026: 8,5–10,5 triệu/kWp cho hệ 50–300+ kWp hòa lưới. Sản lượng 1.300 kWh/kWp/năm (hệ 1 MWp cho 1,2–1,5 triệu kWh). Hoàn vốn khoảng 4 năm |
| `LED_LIGHTING` (bóng) | Chưa có giá | 99.000 đ | 33 kg | 300.000 đ, 240.000 đ, 79 kg | Nhà cung cấp | Rạng Đông: LED tuýp 18 W thay huỳnh quang T8 36 W, giảm 18 W/bóng. V11 đang giả định giảm 40 W/bộ, tức bộ 2 bóng: nếu giữ đơn vị "bộ 2 bóng" thì tiết kiệm 198.000 đ và giảm 67 kg. Có tài liệu Philips về thay LED ở May Nhà Bè làm ví dụ ngành |
| `VFD_MOTOR` (kW) | 1.400.000–2.000.000 đ (chỉ thiết bị) | 1.466.000 đ | 495 kg | 2,5 triệu, 1,6 triệu, 527 kg | Nhà cung cấp | Bảng giá LS 05/2025 chưa VAT: 5,5 kW khoảng 11 triệu, 11 kW khoảng 15 triệu. Mức tiết kiệm 20% điện động cơ vẫn là giả định |
| `BIOMASS_BOILER` (t/h hơi) | Từ 320.000.000 đ (chỉ thân lò) | Xem ghi chú | 804.000 kg (giữ) | 2 tỷ, 2,4 tỷ, 804 t | Nhà cung cấp | Giá 320 triệu (Navis 2024) chưa gồm phụ kiện, lắp đặt, xử lý khí thải nên 2 tỷ của V11 vẫn hợp lý cho trọn gói. Chi phí nhiên liệu: dầu DO khoảng 2,29 triệu đ/t hơi, sinh khối khoảng 0,33 triệu đ/t hơi; với 4.000 t hơi/năm thì tiết kiệm có thể tới 7,8 tỷ, cao hơn nhiều so với 2,4 tỷ của V11. Nhà máy dệt nhuộm phần lớn đốt than chứ không phải dầu, nên **cần thêm phương án than sang sinh khối** với giá than thật |

**Còn thiếu, Thạch tiếp tục xin:** báo giá thật từ 2–3 nhà thầu điện mặt trời, giá đèn LED công nghiệp, giá trọn gói lò hơi sinh khối 1–2 t/h, và giá than cám tại Đông Nam Bộ.

## 4. Quyết định cho giao diện (Vanh)

### B1 – Onboarding, bước chọn ngành

1. Danh sách ngành hiện trong enum: Thép/nhôm, Dệt may, Đồ gỗ, Khác. **Giữ cả 4**, đặt Dệt may lên đầu và chọn sẵn.
2. Ô định mức tự khai: backend có 2 chỉ số, nên làm 2 ô "Điện (kWh/tấn sản phẩm)" và "Hao hụt nguyên liệu (%)". Hiển thị khoảng min–max của ngành làm gợi ý ngay dưới ô (lấy từ `GET /reconciliation/norms`), kèm câu "Để trống nếu chưa biết, hệ thống dùng định mức ngành".
3. Không bắt buộc nhập định mức. Doanh nghiệp nhỏ thường không biết số này.
4. Thêm một dòng nhắc: "Sản phẩm phải tính bằng tấn hoặc kg để phân bổ phát thải và cấp hộ chiếu." (đã gặp khi chạy demo).

### D2 – Ràng buộc nhà máy trên trang Tối ưu

Bảng `facility_optimizer_constraint` đã có 4 trường. Đề xuất:

| Trường | Bắt buộc | Đơn vị hiển thị | Gợi ý cho người dùng |
| --- | --- | --- | --- |
| Diện tích mái dùng được | Không | m² | "Khoảng 6 m² mái cho 1 kWp điện mặt trời" |
| Ngân sách đầu tư tối đa | **Có** | triệu đồng (lưu bằng đồng) | Không đặt sẵn; đây là câu hỏi đầu tiên chủ doanh nghiệp quan tâm |
| Mục tiêu giảm | Không | % so với kỳ đang chọn | Gợi ý 10–20% |
| Năm đạt mục tiêu | Không | năm | Mặc định năm sau |

Thứ tự hiển thị kết quả: số năm hoàn vốn trước, CO2 giảm sau. Chủ xưởng nhỏ quyết định theo tiền, CO2 là lợi ích đi kèm. Ghi rõ dưới mỗi giải pháp nếu số vẫn là giả định.

## 5. Bàn giao ngày 13/12/2026

| Ai | Việc |
| --- | --- |
| Thắng | Đã chạy V15 và kiểm tra bằng HTTP. Hệ số điện gắn với năm kiểm kê: 2023 dùng 0,6592 và từ 2024 dùng 0,6187 kg CO₂/kWh cho tới phiên bản kế tiếp. Dòng cũ vẫn truy xuất được theo ID. |
| Vanh | B1 và D2 theo mục 4 |
| Thạch | Xác nhận nguồn gốc hệ số nguyên liệu và báo giá dùng cho nhà máy ở mục 3 |

### Kết quả kiểm tra trên PostgreSQL

Khi nhập 1 tấn qua API hoạt động, bông xơ cho 2.100 kg CO₂e, sợi bông 4.200 kg và polyester tái chế 1.100 kg. Bông xơ dùng mã riêng `MAT_COTTON_FIBRE`. Mã `MAT_COTTON` của V6 vẫn tính 5.900 kg cho dữ liệu cũ. Bảng CSV giữ khóa danh mục M1 `VN_GRID_2025` để tra cứu điện lưới. Backend chọn phiên bản `ELEC_GRID_VN` theo ngày hóa đơn.

Hơi nước mua ngoài từ lò dầu dùng `POST /activities`, với `category=PURCHASED_STEAM`, `subType=OIL_BOILER`, khối lượng bằng kg hoặc tấn. Với giả định của V11, 1 tấn hơi ứng với 75 lít dầu × 2,68 = 201 kg CO₂e thuộc Scope 2. Doanh nghiệp tự đốt dầu khai nhiên liệu ở Scope 1. Các hệ số vận chuyển đường bộ, biển, sắt và hàng không theo chiều vào/ra đã có trong V6.

D1 dùng giá điện kịch bản 1.833 đ/kWh và hệ số lưới 0,6187. Các mức giảm và tiền tiết kiệm sau đã được đối chiếu với phản hồi `GET /optimizer/options`.

| Giải pháp và đơn vị | Vốn mẫu (đ) | Tiết kiệm (đ/năm) | Giảm (kg CO₂e/năm) |
| --- | ---: | ---: | ---: |
| Điện áp mái, 1 kWp | 9.500.000 | 2.382.900 | 804,31 |
| LED, bộ 2 bóng | 300.000 | 197.964 | 66,8196 |
| Biến tần, 1 kW | 1.700.000 | 1.466.400 | 494,96 |
| Lò dầu sang sinh khối, 1 t/h | 2.000.000.000 | 2.400.000.000 | 804.000 |

Giá của cả bốn giải pháp mang cờ giả định. Khi có báo giá nhà máy, cần cập nhật chi phí trọn gói, loại nhiên liệu và số giờ vận hành trước khi sử dụng cho quyết định đầu tư.

## Nguồn

- [Thư viện Pháp luật – Công văn 11232/BNNMT-BĐKH, hệ số lưới điện 2024](https://thuvienphapluat.vn/cong-van/Tai-nguyen-Moi-truong/Cong-van-11232-BNNMT-BDKH-2026-cong-bo-ket-qua-tinh-toan-He-so-phat-thai-cua-luoi-dien-Viet-Nam-2024-729812.aspx)
- [Netzero2050 – Công bố hệ số lưới điện 2024](https://netzero2050.vn/cong-bo-he-so-phat-thai-luoi-dien-viet-nam-nam-2024/)
- [Envi Solutions – Tính phát thải điện năng](https://envi-solutions.com/tinh-phat-thai-dien-nang-2/)
- [Greencalculus – Apparel & textile PCF calculator (trung vị Textile Exchange / Higg MSI)](https://greencalculus.com/calculators/sector-pcf-apparel-textile-calculator/)
- [Climes – Textile PCF calculator](https://www.climes.io/textiles-and-apparel)
- [ResearchGate – Comparative LCA of cotton, polyester and regenerated cellulose](https://www.researchgate.net/publication/412948348_Life_Cycle_Assessment_LCA_for_Supply_Chain_Optimization_Comparative_LCA_of_Cotton_Polyester_and_Regenerated_Cellulose_Fibers)
- [Sustainability (MDPI) – Reviewing LCA in the textile industry](https://doi.org/10.3390/su152115267)
- [ResearchGate – Electric energy consumption in cotton textile processing stages](https://www.researchgate.net/publication/223060218_Electric_energy_consumption_in_the_cotton_textile_processing_stages)
- [Vasudha Foundation – Electrifying the textile industry (Ấn Độ)](https://www.vasudha-foundation.org/wp-content/uploads/Textile-DEF-Report_FINAL_LD-24-07-25.pdf)
- [PMC – Resource utilization in textile sub-sectors](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC11024048/)
- [VNEEC – Tiết kiệm năng lượng ngành dệt may](http://vneec.gov.vn/tin-tuc/hop-tac-quoc-te/t42921/nang-cao-nang-luc-tiet-kiem-nang-luong-cho-can-bo-quan-ly-nang-luong-nganh-det-may)
- [Wikipedia – Yarn realisation](https://www.wikipedia.org/wiki/Yarn_realisation)
- [Fibres & Textiles – Comber noil and yarn properties](https://yadda.icm.edu.pl/baztech/element/bwmeta1.element.baztech-f5b2a9b1-2387-43a2-a2f6-f860e25bdfd2/c/3_yilmaz_yelkovan_tirak_fibres_2017_4.pdf)
- [Lectra – Material waste in fashion manufacturing](https://www.lectra.com/en/library/material-waste-in-fashion-manufacturing-causes-impact-and-how-to-prevent-it)
- [University of Alabama – Zero-waste design thesis](https://ir-api.ua.edu/api/core/bitstreams/f87394b5-40a6-45ae-82a1-39fb5c0323e9/content)
- [Cambridge – Fabric waste in Bangladesh garment factories](https://www-esdmphil.eng.cam.ac.uk/about-the-programme/dissertations/2018-19/ahmed-ashfaque-hamid-fardin)
- [DHC Solar – Giá lắp điện mặt trời 2026](https://www.dhcsolar.com/lap-dat-dien-mat-troi/)
- [HG Solar – Bảng giá điện mặt trời 2026 cho doanh nghiệp](https://hgsolar.vn/tin-tuc/bang-gia-chi-phi-lap-dien-nang-luong-mat-troi-moi-nhat-2026-danh-cho-ho-gia-dinh-va-doanh-nghiep-n647.html)
- [Promax – Báo giá điện mặt trời áp mái 2026–2027](https://promaxgroup.com.vn/bao-gia-lap-dat-dien-mat-troi-ap-mai/)
- [Thư viện Pháp luật – Bảng giá điện sản xuất 2026](https://thuvienphapluat.vn/phap-luat/ho-tro-phap-luat/bang-gia-dien-san-xuat-2026-cap-nhat-moi-nhat-gia-ban-le-dien-cho-cac-nganh-san-xuat-2026-bao-nhieu-149792-265679.html)
- [Investing.com (Vietstock) – Biểu giá điện từ 01/11/2026](https://vn.investing.com/news/economy-news/chi-tiet-bieu-gia-ban-le-dien-moi-ap-dung-tu-ngay-1112026-2753960)
- [Rạng Đông – Giải pháp chiếu sáng nhà xưởng](https://thuvien.rangdong.com.vn/bitstream/123456789/621/1/2.%20Gi%e1%ba%a3i%20ph%c3%a1p%20chi%e1%ba%bfu%20s%c3%a1ng%20Nha%20xuong.pdf)
- [Philips – Case study LED tại May Nhà Bè](https://www.assets.signify.com/is/content/Signify/Assets/philips-lighting/vietnam/20240404-philips-mas-ledtube-case-study-cty-may-nha-be.pdf)
- [Etinco – Bảng giá biến tần LS](https://etinco.vn/wp-content/uploads/bang-gia-bien-tan-ls.pdf)
- [Navis Group – Bảng giá lò hơi biomass](https://navisgroup.vn/bang-gia-lo-hoi-dot-biomass-48020324/)
- [Cơ khí Nguyên Phúc – So sánh chi phí nhiên liệu lò hơi](https://cokhinguyenphuc.com/tin-tuc/so-sanh-chi-phi-nhien-lieu-dot-lo-hoi.html)
- [Cơ khí Nguyên Phúc – Cải tạo lò hơi sang biomass](https://cokhinguyenphuc.com/tin-tuc/cai-tao-lo-hoi-sang-dot-biomass.html)
