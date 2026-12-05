# Production deployment — K2 / K1

Compose production độc lập với development. Chạy các lệnh từ root repo; không ghép hai file Compose.

## Biến môi trường và khóa ký

Sao chép `.env.production.example` thành `.env.production` (không commit), thay mọi `REPLACE_*` và domain. JWT phải ngẫu nhiên ít nhất 32 byte; mật khẩu storage/DB phải do người vận hành cung cấp. Placeholder trong file mẫu không phải secret hợp lệ để triển khai.

```sh
docker compose --env-file .env.production -f docker-compose.prod.yml config --quiet
```

Không in cấu hình đã resolve ra log với secret thật. Biến shell ưu tiên hơn env file; dùng shell sạch hoặc kiểm tra các biến đã export. Backend luôn bật `prod`, kiểm tra JWT/S3 trước khi tạo DB client. Thiếu/rỗng/trắng/giá trị mẫu khiến backend dừng. S3 secret vẫn bắt buộc nếu chọn storage local.

Signing có hai cách, giữ theo [hướng dẫn K3](passport-signing-vault.md):

- `PASSPORT_SIGNER=local`: đặt khóa bền đã được provision trong `secrets/passport-signing-key.txt`, mount read-only ở `/run/secrets`. File phải đọc được bởi user `ecotrace` của image, không world-readable; không khởi động bằng khóa tạm. Giữ khóa cũ để xác minh hộ chiếu cũ.
- `PASSPORT_SIGNER=vault`: cung cấp `VAULT_ADDR`, `VAULT_TOKEN` và tên/mount Transit như K3. Backend phải truy cập Vault bền; không dùng Vault dev/root token. Mount `secrets/` không được dùng cho signer này.

Thư mục `secrets/`, env thật và chứng chỉ không đưa vào Git. PostgreSQL/MinIO/AI/backend/frontend không publish cổng host. Kiểm tra cấu hình bằng dữ liệu giả: `python scripts/test_production_config.py`.

## Giới hạn trước khi đưa vào sử dụng

`http://minio:9000` chỉ truy cập được trong Docker. S3 presigner hiện dùng cùng endpoint với client. Trước go-live đầy đủ cần thiết kế public HTTPS endpoint cho storage, quyền truy cập, CORS và CSP phù hợp. Không thay host của URL sau khi ký hoặc mở public bucket để né lỗi. K1 chỉ kiểm chứng HTTPS cho app/API/QR, không tự giải quyết phụ thuộc này.
