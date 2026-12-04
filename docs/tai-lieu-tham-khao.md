# Tài liệu tham khảo của dự án EcoTrace

> Cập nhật: 04/12/2026. Gom mọi tài liệu tham khảo đang được dùng hoặc nhắc tới trong dự án, chia theo chủ đề.
> Các mốc pháp lý và số liệu thay đổi theo thời gian: đối chiếu với văn bản gốc mới nhất trước khi đưa vào báo cáo hoặc proposal.

## 1. Tài liệu nội bộ của nhóm

| Tài liệu | Nội dung |
| --- | --- |
| [EcoTrace_Global.md](../EcoTrace_Global.md) | Tài liệu kỹ thuật đầy đủ: backend, frontend, cơ sở dữ liệu |
| [emission-methodology.md](./emission-methodology.md) | Phương pháp tính phát thải và phân bổ về sản phẩm |
| [product-ideas.md](./product-ideas.md) | Vấn đề, giải pháp, thị trường, mô hình kinh doanh, rủi ro |
| [task-backlog.md](./task-backlog.md) | Kế hoạch 3 tuần, phân vai, tiến độ |
| [kien-thuc-can-tim-hieu.md](./kien-thuc-can-tim-hieu.md) | Kiến thức mỗi thành viên cần tìm hiểu trước |
| [nguon-tham-khao-doi-thu.md](./nguon-tham-khao-doi-thu.md) | Nguồn về đối thủ và bối cảnh thị trường |
| [passport-signing-vault.md](./passport-signing-vault.md) | Ký hộ chiếu bằng HashiCorp Vault, đổi khóa |
| [ai-service/README.md](../ai-service/README.md), [ai-service/eval/README.md](../ai-service/eval/README.md) | AI đọc chứng từ, bộ đánh giá độ chính xác |
| `EcoTrace.pdf` (proposal cuộc thi) và `EcoTrace_TomTat.docx` | Gửi riêng qua Zalo/Drive, không đưa lên repo vì có thông tin cá nhân |

## 2. Quy định của Liên minh châu Âu

| Văn bản | Liên quan đến dự án | Nguồn |
| --- | --- | --- |
| CBAM – Cơ chế điều chỉnh carbon biên giới, giai đoạn chính thức từ 01/01/2026 | Thép, nhôm, xi măng, phân bón, điện, hydro; nhà sản xuất ngoài EU cung cấp số liệu phát thải nhúng | [European Commission – CBAM definitive regime](https://taxation-customs.ec.europa.eu/carbon-border-adjustment-mechanism/cbam-definitive-regime_en) |
| DPP – Hộ chiếu sản phẩm số | Triển khai theo nhóm hàng; hồ sơ QR của EcoTrace không phải là DPP | [European Commission – Digital Product Passport](https://single-market-economy.ec.europa.eu/single-market/digital-product-passport_en) |
| CSRD – Chỉ thị báo cáo phát triển bền vững (đã sửa đổi bởi gói Omnibus năm 2025) | Nhãn hàng lớn phải báo cáo Scope 3, nên đòi số liệu từ nhà cung cấp | [European Commission – Corporate sustainability reporting](https://finance.ec.europa.eu/capital-markets-union-and-financial-markets/company-reporting-and-auditing/company-reporting/corporate-sustainability-reporting_en) |
| ESPR – Quy định thiết kế sinh thái cho sản phẩm bền vững | Nền tảng pháp lý của DPP, dệt may đi đầu | [European Commission – ESPR](https://commission.europa.eu/energy-climate-change-environment/standards-tools-and-labels/products-labelling-rules-and-requirements/ecodesign-sustainable-products-regulation_en) |
| EUDR – Quy định chống phá rừng | Hướng mở rộng: gỗ, cà phê, cao su, ca cao | [European Commission – EUDR](https://environment.ec.europa.eu/topics/forests/deforestation/regulation-deforestation-free-products_en) |

## 3. Quy định của Việt Nam

| Văn bản | Nội dung | Nguồn |
| --- | --- | --- |
| Quyết định 42/2026/QĐ-TTg | Danh mục 2.441 cơ sở phải kiểm kê khí nhà kính, hiệu lực từ 25/09/2026 | [Cổng thông tin Chính phủ](https://vanban.chinhphu.vn/?classid=1&docid=219154&orggroupid=3&pageid=27160) |
| Nghị định 06/2022/NĐ-CP | Giảm nhẹ phát thải khí nhà kính và bảo vệ tầng ô-dôn | – |
| Nghị định 119/2025/NĐ-CP | Sửa đổi, bổ sung Nghị định 06/2022 | [Cổng thông tin Chính phủ](https://chinhphu.vn/?classid=1&docid=213875&pageid=27160&typegroupid=4) |
| Nghị định 83/2026/NĐ-CP | Sửa đổi, bổ sung Nghị định 06/2022 | [Cục Biến đổi khí hậu](https://dcc.mae.gov.vn/Pages/chitietvanbanquypham-DCC.aspx?ItemID=339) |
| Luật Bảo vệ môi trường 2020 | Cơ sở pháp lý cho kiểm kê khí nhà kính và thị trường carbon trong nước | – |
| Nghị định 13/2023/NĐ-CP | Bảo vệ dữ liệu cá nhân: áp dụng khi xin, che và lưu chứng từ của doanh nghiệp | – |

Nguồn của mục 2 và 3 phần lớn lấy từ phụ lục của proposal `EcoTrace.pdf` (kiểm tra ngày 01/11/2026).

## 4. Tiêu chuẩn kiểm kê và nguồn hệ số phát thải

| Tài liệu | Dùng ở đâu | Nguồn |
| --- | --- | --- |
| GHG Protocol – Corporate Standard và Scope 3 Standard | Phân loại Scope 1, 2, 3 và 15 hạng mục Scope 3 | [ghgprotocol.org](https://ghgprotocol.org/corporate-standard) |
| ISO 14064-1:2018 | Tiêu chuẩn kiểm kê khí nhà kính cấp tổ chức | [ISO](https://www.iso.org/standard/66453.html) |
| IPCC 2006 Guidelines và cơ sở dữ liệu hệ số EFDB | Hệ số nhiên liệu (dầu diesel, xăng, than) | [IPCC 2006 Guidelines](https://www.ipcc-nggip.iges.or.jp/public/2006gl/), [EFDB](https://www.ipcc-nggip.iges.or.jp/EFDB/main.php) |
| Hệ số lưới điện Việt Nam (Cục Biến đổi khí hậu công bố) | Hệ số điện 0,6592 kgCO2e/kWh (migration V7); cần đối chiếu số chính thức từng năm | – |
| UK Government GHG Conversion Factors (DEFRA/DESNZ) | Hệ số LPG, khí tự nhiên, vận tải | [gov.uk](https://www.gov.uk/government/collections/government-conversion-factors-for-company-reporting) |
| GLEC Framework (Smart Freight Centre) | Hệ số vận tải hàng hóa | [smartfreightcentre.org](https://www.smartfreightcentre.org) |
| Giá trị mặc định CBAM của EU | Hệ số thép (bản demo) | Xem trang CBAM ở mục 2 |
| worldsteel | Hệ số thép lò điện (giả định, migration V8) | [worldsteel.org](https://worldsteel.org) |
| International Aluminium Institute (IAI) | Hệ số nhôm nguyên sinh và tái chế (giả định, V8) | [international-aluminium.org](https://international-aluminium.org) |
| ICE Database (Circular Ecology) | Hệ số gỗ xẻ, ván ép, MDF (giả định, V8) | [circularecology.com](https://circularecology.com/embodied-carbon-footprint-database.html) |
| ecoinvent | Kho hệ số thương mại (đối thủ VertZéro đang dùng) | [ecoinvent.org](https://ecoinvent.org) |

**Lưu ý:** các hệ số và định mức gắn nhãn "GIẢ ĐỊNH" trong migration V8, V10, V11 mới là số tham khảo, chưa đối chiếu với văn bản gốc. Thạch cần thay bằng số có nguồn (task P2, D1).

## 5. Đối thủ và thị trường

Xem [nguon-tham-khao-doi-thu.md](./nguon-tham-khao-doi-thu.md): VertZéro (FPT), Zeroboard, GreenSwift, BSI Connect Climate, Siemens SUSTAIRA, các bài báo về thị trường kiểm kê khí nhà kính tại Việt Nam. Đối thủ quốc tế trong ngành dệt may: Higg FEM, Carbonfact, Sustainabill (xem [product-ideas.md](./product-ideas.md)).

## 6. Tài liệu kỹ thuật

**AI và học máy (Khải, Hoàng)**

- Angelopoulos & Bates, *A Gentle Introduction to Conformal Prediction and Distribution-Free Uncertainty Quantification*: [arXiv:2107.07511](https://arxiv.org/abs/2107.07511)
- scikit-learn: [Probability calibration](https://scikit-learn.org/stable/modules/calibration.html), [IsolationForest](https://scikit-learn.org/stable/modules/generated/sklearn.ensemble.IsolationForest.html)
- [MAPIE](https://github.com/scikit-learn-contrib/MAPIE) – thư viện conformal prediction cho Python
- Gemini API: [Embeddings](https://ai.google.dev/gemini-api/docs/embeddings), [Structured output](https://ai.google.dev/gemini-api/docs/structured-output)
- Google OR-Tools: [Mixed-Integer Programming](https://developers.google.com/optimization/mip)

**Backend và hạ tầng (Thắng, Vanh)**

- [Spring Boot](https://docs.spring.io/spring-boot/), [Flyway](https://documentation.red-gate.com/flyway), [Testcontainers for Java](https://java.testcontainers.org/)
- HashiCorp Vault: [Transit secrets engine](https://developer.hashicorp.com/vault/docs/secrets/transit)
- [Let's Encrypt – Getting started](https://letsencrypt.org/getting-started/)
- OWASP: [Forgot Password Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html)

**Giao diện (Vanh)**

- MDN: [SubtleCrypto.digest()](https://developer.mozilla.org/en-US/docs/Web/API/SubtleCrypto/digest) – băm file trên trình duyệt cho trang xác minh Merkle
- [Recharts](https://recharts.org/) – biểu đồ, kể cả đường cong MACC

**Kinh doanh và thuyết trình (Thạch)**

- Rob Fitzpatrick, *The Mom Test* – phương pháp phỏng vấn khách hàng: [momtestbook.com](https://www.momtestbook.com/)
