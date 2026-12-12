# Scope 2 từ dữ liệu hóa đơn đã duyệt

## Hợp đồng S2-01 và S2-06

`POST /api/v1/periods/{id}/scope2/preview` tính thử cho **một hóa đơn điện lưới** trong kỳ báo cáo của doanh nghiệp đang đăng nhập. Vai trò Owner hoặc Editor được gọi API. Máy chủ xác định vùng lưới từ nhà máy của kỳ báo cáo và chọn hệ số hiệu lực vào ngày cuối kỳ hóa đơn. Cách chọn này giống luồng nhập chứng từ điện hiện có.

Trên trang Chứng từ, có thể mở một tệp JSON theo mẫu bên dưới. Trình duyệt kiểm tra trường và định dạng, điền vào biểu mẫu rồi chờ người dùng bấm tính. Tệp có trường ngoài danh sách bị từ chối ngay tại máy. Giao diện chỉ gửi các trường đã được duyệt theo danh sách dưới đây. Lời gọi JSON chỉ đọc dữ liệu tham chiếu và trả kết quả. Có thể tính lại cùng đầu vào mà không tạo hoạt động, bản ghi phát thải hay dữ liệu Dashboard.

| Trường | Bắt buộc | Ý nghĩa |
| --- | --- | --- |
| `startDate`, `endDate` | Có | Ngày đầu/cuối kỳ điện theo dạng `YYYY-MM-DD`. Ngày cuối nằm trong kỳ báo cáo. Nếu ngày đầu sớm hơn kỳ báo cáo, kết quả có cảnh báo. |
| `quantity` | Có | Tổng điện năng lớn hơn 0, tối đa 12 chữ số phần nguyên và 6 chữ số thập phân. |
| `unit` | Có | `kWh` hoặc `MWh`. |
| `bandQuantities` | Tùy chọn | Các lượng điện không âm theo khung giờ, cùng đơn vị và độ chính xác với `quantity`. Tổng theo khung giờ lệch quá 1% trả lỗi. |

Tên doanh nghiệp, tên tệp, số tiền, mã số thuế, mã khách hàng, mã công tơ và tệp chứng từ ở lại phía người dùng. Thành phần gọi API tạo đối tượng JSON từ các trường đã duyệt. Máy chủ trả lỗi nếu nhận trường ngoài danh sách.

```json
{
  "startDate": "2026-07-01",
  "endDate": "2026-07-31",
  "quantity": 1.25,
  "unit": "MWh",
  "bandQuantities": [0.75, 0.50]
}
```

Phản hồi `200` có `periodId`, `facilityId`, `startDate`, `endDate`, `scope`, `method`, `electricityKwh`, `co2eKg`, `factor` và `warnings`. `factor` ghi mã, giá trị, đơn vị, vùng, nguồn, năm nguồn, phiên bản và thời gian hiệu lực. Cảnh báo có mã ổn định cho kỳ hóa đơn bắt đầu trước kỳ báo cáo, tháng đã có bản ghi điện, tháng thiếu điện và tiêu thụ cao. Cảnh báo tăng đột biến dùng ngưỡng trên 1,5 lần trung bình của tối đa ba tháng có dữ liệu gần nhất trong kỳ, với ít nhất hai tháng để so sánh. Đây là cảnh báo rà soát.

- `400 VALIDATION_ERROR` cho thiếu trường, trường ngoài danh sách hoặc kiểu dữ liệu sai. Ví dụ bỏ `quantity` trong mẫu trên sẽ trả lỗi gắn với trường `quantity`.
- `422 SCOPE2_INPUT_INVALID` cho ngày hoặc tổng khung giờ không khớp. `details` ghi trường và mã cần sửa.
- `422 EMISSION_FACTOR_NOT_FOUND` khi không có hệ số theo vùng và ngày hiệu lực của kỳ điện.
- `401` khi chưa đăng nhập, `403` khi thiếu quyền và `404` khi không tìm thấy kỳ báo cáo của doanh nghiệp đang đăng nhập.

## Đối chứng phép tính S2-07

Đáp án bên dưới dùng hệ số **giả lập** `0,6592 kg CO₂e/kWh`, phiên bản 1. Trong mỗi ca, dùng cùng kỳ và phiên bản hệ số khi so sánh các cách đọc.

| Ca | Điện năng đầu vào | Điện năng chuẩn | CO₂e tính tay | CO₂e từ API | Chênh lệch |
| --- | --- | --- | --- | --- | --- |
| S2-KWH | 1.000 kWh | 1.000 kWh | 659,2 kg CO₂e | 659,2 kg CO₂e | 0 kg CO₂e |
| S2-MWH | 1,25 MWh | 1.250 kWh | 824 kg CO₂e | 824 kg CO₂e | 0 kg CO₂e |

Kết quả trên backend cục bộ với PostgreSQL kiểm thử riêng. Bộ Postman chạy 8 ca với 19 xác nhận đạt. Kiểm tra bổ sung xác nhận API yêu cầu đăng nhập, kỳ thuộc doanh nghiệp khác trả 404 và phép tính thử giữ nguyên tổng phát thải đã lưu của kỳ. Kiểm tra trên Chrome xác nhận trang Chứng từ gửi đúng bốn trường bắt buộc và hiển thị hệ số, nguồn cùng lỗi khi nhập ngày sai kỳ.

Ngày 13/12, bộ HTTP trên đã chạy lại với PostgreSQL 18, Flyway V15 và 19/19 xác nhận đạt. Hai kỳ kiểm tra bổ sung trên lưới VN cùng dùng 1 MWh: năm 2023 trả 659,2 kg CO₂e, năm 2024 trả 618,7 kg CO₂e. Kiểm thử giao diện xác nhận mở JSON chưa gửi yêu cầu tính, từ chối JSON thừa trường và giữ đúng lượng MWh thập phân khi gửi.

Khi S2-03 và S2-04 cung cấp dữ liệu đã duyệt, chạy lại các ca trên qua từng cách đọc. Ghi kết quả hệ thống và chênh lệch theo từng hóa đơn.

### S2-07 trên ảnh hóa đơn đã có đáp án

Bộ mẫu gồm ba ảnh 03, 04, 05 của cùng hóa đơn điện giả lập, bố cục E3. Đáp án cho cả ba là 75.280 kWh. Hai lần đọc Gemini đã lưu dùng prompt v7 và v8. Lần đối chứng ngày 13/12 lấy trường điện năng trong từng kết quả đã lưu và gọi API tính thử trên lưới VN. Cả sáu yêu cầu dùng ngày hóa đơn 02/11/2025 làm ngày tham chiếu để cố định hệ số `ELEC_GRID_VN` phiên bản 3, giá trị 0,6187 kg CO₂/kWh. Thử nghiệm này đo riêng sai số truyền từ điện năng sang CO₂e.

| Ảnh | Phiên bản đọc | Điện năng đọc (kWh) | CO₂e tính tay theo đáp án (kg) | CO₂e từ API (kg) | Chênh lệch (kg) |
| --- | --- | ---: | ---: | ---: | ---: |
| 03 | v7 | 75.280 | 46.575,736 | 46.575,736 | 0 |
| 04 | v7 | 75.280 | 46.575,736 | 46.575,736 | 0 |
| 05 | v7 | 75.280 | 46.575,736 | 46.575,736 | 0 |
| 03 | v8 | 82.270 | 46.575,736 | 50.900,449 | +4.324,713 |
| 04 | v8 | 75.270 | 46.575,736 | 46.569,549 | −6,187 |
| 05 | v8 | 75.280 | 46.575,736 | 46.575,736 | 0 |

Để chạy lại, ghép theo tên tệp giữa [đáp án](../ai-service/eval/dataset_photo/labels.json), [kết quả v7](../ai-service/eval/reports/20261029_2340_v7_photo.json) và [kết quả v8](../ai-service/eval/reports/20261205_2320_a2_photo.json). Dùng `raw[].predicted.quantity` và `unit` làm đầu vào API. Lấy điện năng đáp án nhân cùng hệ số để tính cột tham chiếu. Bộ này có một hóa đơn gốc. Việc so sánh XML, lớp chữ PDF và OCR tại máy chờ kết quả của các bộ đọc tương ứng.

### Chạy lại bộ ca HTTP

Trong cơ sở dữ liệu kiểm thử đã chạy Flyway, nạp [hệ số giả lập](../postman/fixtures/scope2-factor.sql). Tạo hai kỳ báo cáo từ 01/07/2026 đến 30/09/2026, chưa có hoạt động điện. Gán vùng lưới `S2-SAMPLE` cho nhà máy thứ nhất và một vùng lưới chưa có hệ số như `S2-NONE` cho nhà máy thứ hai. Dùng token Owner hoặc Editor của cùng doanh nghiệp.

```powershell
postman collection lint postman/collections/scope2-preview
postman collection run postman/collections/scope2-preview --no-report-events `
  -d postman/collections/scope2-preview/cases.json `
  --env-var "api_url=http://127.0.0.1:8080/api/v1" `
  --env-var "token=$env:ECOTRACE_TEST_TOKEN" `
  --env-var "period_id=$env:ECOTRACE_TEST_PERIOD" `
  --env-var "no_factor_period_id=$env:ECOTRACE_NO_FACTOR_PERIOD"
```
