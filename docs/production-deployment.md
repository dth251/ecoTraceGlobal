# Production deployment — K2 / K1

Compose production độc lập với development, cố định tên project `ecotrace-production` để tách network/volume. Chạy các lệnh từ root repo; không ghép hai file Compose, không override tên project bằng `-p` hoặc COMPOSE_PROJECT_NAME trùng development. Cổng 80/443 cần để trống trước khi chạy.

## Biến môi trường và khóa ký

Sao chép `.env.production.example` thành `.env.production` (không commit), điền mọi secret đang để trống, thay mọi `REPLACE_*` và domain. JWT phải ngẫu nhiên ít nhất 32 byte; mật khẩu storage/DB phải do người vận hành cung cấp. File mẫu chưa đủ cấu hình để chạy production.

```sh
docker compose --env-file .env.production -f docker-compose.prod.yml config --quiet
```

Không in cấu hình đã resolve ra log với secret thật. Biến shell ưu tiên hơn env file; dùng shell sạch hoặc kiểm tra các biến đã export. Backend luôn bật `prod`, kiểm tra JWT/S3 trước khi tạo DB client. Thiếu/rỗng/trắng/giá trị mẫu khiến backend dừng. S3 secret vẫn bắt buộc nếu chọn storage local.

Signing có hai cách, giữ theo [hướng dẫn K3](passport-signing-vault.md):

- `PASSPORT_SIGNER=local`: đặt khóa bền đã được provision trong `secrets/passport-signing-key.txt`, mount read-only ở `/run/secrets`. File phải đọc được bởi user `ecotrace` của image, không world-readable; không khởi động bằng khóa tạm. Giữ khóa cũ để xác minh hộ chiếu cũ.
- `PASSPORT_SIGNER=vault`: cung cấp `VAULT_ADDR`, `VAULT_TOKEN` và tên/mount Transit như K3. Backend phải truy cập Vault bền; không dùng Vault dev/root token. Mount `secrets/` không được dùng cho signer này.

Thư mục `secrets/`, env thật và chứng chỉ không đưa vào Git. AI image loại env, DB/cache/output của development khỏi build context bằng `.dockerignore`. PostgreSQL/MinIO/AI/backend/frontend không publish cổng host. Kiểm tra cấu hình và quy tắc build context bằng dữ liệu giả: `python scripts/test_production_config.py`.

Compose production này chỉ hỗ trợ `STORAGE_TYPE=s3`, không có tùy chọn local: cấu hình public URL/quyền thư mục cho local chưa thuộc phạm vi triển khai. Khi chạy JAR trực tiếp với local storage, guard vẫn bắt buộc cả JWT và S3 secret; người vận hành phải tự cấp thư mục ghi được và STORAGE_PUBLIC_BASE_URL HTTPS đúng domain.

## Giới hạn trước khi đưa vào sử dụng

`http://minio:9000` chỉ truy cập được trong Docker. S3 presigner hiện dùng cùng endpoint với client. Trước go-live đầy đủ cần thiết kế public HTTPS endpoint cho storage, quyền truy cập, CORS và CSP phù hợp. Không thay host của URL sau khi ký hoặc mở public bucket để né lỗi. K1 chỉ kiểm chứng HTTPS cho app/API/QR, không tự giải quyết phụ thuộc này.

## HTTPS khi có VPS/domain (Linux)

K1 mới chuẩn bị cấu hình và kiểm thử local. Trên VPS cài Docker Compose và Certbot theo hướng dẫn hệ điều hành; DNS phải trỏ về VPS và TCP 80/443 phải mở. Không thực hiện các lệnh VPS trên máy Windows hiện tại.

1. Trong env production đặt APP_DOMAIN bằng hostname thật không gồm scheme/path. Đặt `TLS_CERT_DIR=/etc/letsencrypt`, `ACME_WEBROOT_DIR=/var/www/certbot`, `NGINX_TEMPLATE_PATH=./infra/nginx.bootstrap.conf`. Tạo thư mục bằng `sudo mkdir -p /etc/letsencrypt /var/www/certbot`.
2. Khởi động bootstrap riêng, chưa cần certificate hay upstream:

```sh
docker compose --env-file .env.production -f docker-compose.prod.yml up -d proxy
sudo certbot certonly --webroot -w /var/www/certbot -d YOUR_DOMAIN --email YOUR_EMAIL --agree-tos
```

Thay YOUR_DOMAIN/YOUR_EMAIL bằng giá trị thật. Certbot ghi certificate bền trên host. Mount toàn bộ `/etc/letsencrypt` để symlink `live` → `archive` hoạt động; Nginx chỉ đọc khóa, không commit khóa.

3. Khi đã có certificate, đổi `NGINX_TEMPLATE_PATH=./infra/nginx.prod.conf`; khởi động upstream rồi kiểm tra template mới trước khi thay proxy đang chạy:

```sh
docker compose --env-file .env.production -f docker-compose.prod.yml up -d postgres minio minio-init ai-service backend frontend
docker compose --env-file .env.production -f docker-compose.prod.yml run --rm --no-deps proxy nginx -t
docker compose --env-file .env.production -f docker-compose.prod.yml up -d --force-recreate proxy
```

Nếu preflight lỗi, giữ bootstrap và sửa trước. Kiểm tra HTTP 308 giữ path/query, chain/hostname certificate, SPA deep-link, đăng nhập/API và `/verify/...` qua HTTPS. `PUBLIC_VERIFY_BASE_URL`/CORS lấy từ APP_DOMAIN. Kiểm tra cổng nội bộ không public.

4. Sau khi TLS công khai đạt, bỏ comment dòng HSTS trong `infra/nginx.prod.conf`, chạy preflight và recreate proxy như trên. Không preload/includeSubDomains. Browser ghi nhớ HSTS nên quay lại HTTP không sửa được lỗi certificate cho client đã nhận HSTS.

### Gia hạn và rollback

Dùng timer Certbot của hệ điều hành (`systemctl list-timers`), không tạo timer trùng. Tạo deploy hook executable tại `/etc/letsencrypt/renewal-hooks/deploy/ecotrace-nginx`, thay thư mục minh họa bằng đường dẫn repo deployment:

```sh
#!/bin/sh
set -eu
cd /ABSOLUTE/PATH/TO/REPO
docker compose --env-file .env.production -f docker-compose.prod.yml exec -T proxy nginx -t
docker compose --env-file .env.production -f docker-compose.prod.yml exec -T proxy nginx -s reload
```

Chạy `sudo certbot renew --dry-run`. Nếu cần kiểm tra deploy hook trong dry-run, dùng `--run-deploy-hooks` theo phiên bản Certbot. Chỉ reload sau `nginx -t` đạt; xử lý lỗi trước khi cert cũ hết hạn.

Rollback: phục hồi TLS template đã biết tốt, preflight rồi recreate. Trước khi bật HSTS, có thể đổi template về bootstrap và recreate để trả 503 bảo trì. Không xóa cert/volume; không dùng `down --volumes` trên production.

### Kiểm thử cục bộ

`python scripts/test_https_proxy.py` tạo project Docker tên/cổng loopback ngẫu nhiên, certificate thử và trust context riêng; không cài CA vào máy. Cần Docker và OpenSSL (Windows có thể dùng bản kèm Git). Script chỉ dọn project do nó tạo. `python scripts/test_production_config.py` chỉ kiểm tra config bằng biến giả.

Test local không thay thế nghiệm thu domain, cert và gia hạn thật; K1 giữ `[~]` đến khi các bước VPS hoàn thành.
