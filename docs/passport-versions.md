# K6 — phiên bản và thu hồi hộ chiếu

Một chuỗi phiên bản gắn với doanh nghiệp + kỳ + sản phẩm. Mỗi bản có UUID/publicCode riêng. Bản mới nhất chưa thu hồi là bản hiện hành; bản cũ vẫn giữ nội dung, chữ ký và snapshot Merkle tại thời điểm cấp.

## API

- POST `/periods/{id}/passports` `{productId}`: chỉ tạo v1 nếu chưa có chuỗi; nếu có trả 409 `PASSPORT_ALREADY_EXISTS`.
- POST `/passports/{id}/replace` `{reason}`: chỉ OWNER cùng tenant; id phải là cuối chuỗi (kể cả cuối chuỗi đã thu hồi), lý do sau trim 1–1000 ký tự. Trả 201 bản mới. Cấp mới vẫn cần kỳ khóa và qua readiness PRE_ISSUE.
- POST `/passports/{id}/revoke` `{reason}`: chỉ OWNER cùng tenant; trả 204. Gửi lặp không thay lý do/người/thời điểm đã ghi hoặc nhân đôi audit.
- List và public verify thêm versionNumber, previousPublicCode, replacementPublicCode, latestPublicCode. Null có thể bị bỏ khỏi JSON theo cấu hình hiện tại.
- Public verify và Merkle proof dùng status VALID/SUPERSEDED/REVOKED; signatureValid tách riêng. REVOKED ưu tiên nếu một bản vừa bị thu hồi vừa có bản sau. Lý do và actor không xuất hiện trên public API.

QR cũ không tự chuyển trang. Người xem thấy bản lịch sử và liên kết đến bản mới nhất; liên kết này có thể dẫn đến bản đã thu hồi. Thu hồi bản mới không làm bản cũ sống lại. Membership proof luôn dùng snapshot của đúng bản đang hỏi; proof hợp lệ của SUPERSEDED chỉ chứng minh thuộc bản lịch sử.

Payload mới dùng schemaVersion 3, ký thêm versionNumber và previousPublicCode. Bộ kiểm tra vẫn hỗ trợ legacy/schema 1 và schema 2; schema 2/3 đều kiểm tra publicCode đã ký, không chấp nhận schema lạ. Không đổi thuật toán ET-MERKLE-SHA256-V1.

## Migration V17

Chạy sau V16. Backfill theo `issued_at ASC, id ASC` trong mỗi tổ hợp, version từ 1, liên kết bằng previous_passport_id; không ký lại hoặc sửa payload/hash/signature/key_id/snapshot. Lý do/actor thu hồi legacy giữ null vì dữ liệu trước đó không ghi.

Trước migration, đối chiếu nhóm có nhiều bản:

```sql
SELECT organization_id,period_id,product_id,count(*)
FROM passport GROUP BY organization_id,period_id,product_id HAVING count(*)>1;
```

Sau migration:

```sql
SELECT public_code,version_number,previous_passport_id,revoked_at
FROM passport ORDER BY organization_id,period_id,product_id,version_number;
```

DB có unique version trong tổ hợp, unique previous và FK buộc cùng tổ hợp. Service khóa product row trước issue/replace để serialize; snapshot hoặc ký lỗi rollback toàn bộ bản mới. Việc thu hồi khóa passport row riêng.

Kiểm chứng migration tự động tạo schema V16 thật, chèn bản legacy trùng timestamp rồi chạy V17; nội dung ký không đổi, thứ tự UUID ổn định và không tạo được hai đầu chuỗi.

## Giới hạn demo

Không có quy trình chỉnh số liệu kỳ đã khóa: bản thay thế demo có thể dùng cùng dữ liệu với mã/thời điểm/chữ ký mới. Hộ chiếu vẫn tự khai báo, không thành chứng thư đã thẩm định nhờ phiên bản hoặc xác thực email. Nghiệm thu SMTP/HTTPS/storage và vận hành doanh nghiệp thực hiện riêng.
