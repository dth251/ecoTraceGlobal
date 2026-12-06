# Tự duyệt qua các lần chạy eval (A7)

- Cập nhật: 2026-12-06 21:35 · mô hình `a5-v1`, ngưỡng 0.00950300562257868

| Lần chạy | Bộ dữ liệu | Trường | Tỷ lệ tự duyệt | Sai trong số tự duyệt | Cận trên 95% | Ghi chú |
|---|---|---|---|---|---|---|
| 20261205_2313_a2_bo36 | dataset | 408 | 90.0% | 0 (0.00%) | 0.81% | trong mẫu, chấm lại |
| 20261205_2319_a2_holdout | dataset_holdout | 612 | 90.0% | 2 (0.36%) | 1.14% | trong mẫu, chấm lại |
| 20261205_2320_a2_photo | dataset_photo | 74 | 75.7% | 0 (0.00%) | 5.21% | trong mẫu, chấm lại |
| 20261206_2132_a7_holdout2 | dataset_holdout2 | 408 | 90.7% | 0 (0.00%) | 0.81% | ngoài mẫu |

Lần chạy "trong mẫu" đã dùng để huấn luyện và chọn ngưỡng nên tỷ lệ sai lạc quan. Chỉ các lần chạy ngoài mẫu (chứng từ mới, nhất là chứng từ thật) mới kiểm chứng được mục tiêu ≤ 1%.
