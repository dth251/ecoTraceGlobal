# Kết quả triển khai K2, K1 và G1 — 05/12/2026

Nhánh: `codex/k2-k1-g1`, base `ff5ca67`. Tự triển khai trong chat theo lựa chọn người dùng; một lượt review độc lập toàn nhánh, sau đó sửa và kiểm thử các phát hiện quan trọng.

## Kết quả

| Phần | Trạng thái | Bằng chứng |
| --- | --- | --- |
| K2 | Hoàn thành | Guard chạy trước bean/DB ở profile prod; kiểm tra cả Unicode whitespace, sample và giới hạn byte; production Compose tách project/volume khỏi dev. |
| K1 | Hoàn thành chuẩn bị local, còn nghiệm thu công khai | Bootstrap không cần certificate; TLS proxy giữ URI/header; HTTP 308 chống redirect theo Host; HSTS bật được riêng HTTPS; runbook cấp/gia hạn/rollback. |
| G1 | Hoàn thành | Java stdlib; snapshot bất biến; hash từ file gốc; chuẩn hóa/sắp xếp/odd-node theo version; lọc đúng tenant, kỳ và ENTERED. Không thêm API/migration/chữ ký G2. |

## Kiểm chứng đã chạy

- `backend/mvnw.cmd -f backend/pom.xml -q verify` từ root: 81 unit test + 20 integration test, 0 failure/error/skip. PostgreSQL và Vault thật qua Testcontainers. Các cảnh báo Mockito/JVM self-attach và commons-logging đã có ở baseline, không phải test failure.
- `python scripts/test_production_config.py`: 5 test đạt; dùng env/file giả, bao gồm kiểm tra build context bằng Docker với `.env` và DB giả; không dùng thông tin thật.
- `python scripts/test_https_proxy.py`: 4 test đạt; Docker project/cổng loopback riêng, certificate tạm, trust context riêng. Không cài chứng chỉ lên máy người dùng.
- Mutation test trong bản sao template tạm: đảo upstream backend/frontend làm assertion TLS routing thất bại như mong đợi; cấu hình thật không bị đảo.
- Vector Merkle tính độc lập bằng Python hashlib, đối chiếu single-leaf bằng OpenSSL; reviewer đối chiếu toàn bộ roots/layers/mapping cho 1/2/3/5 chứng từ.
- RED→GREEN đã quan sát cho guard/builder/service chưa tồn tại, Compose chưa tồn tại; sau review có regression RED→GREEN cho project collision, Unicode whitespace, local-storage option và AI build context chứa dữ liệu giả.
- `git diff --check` đạt. Không provision VPS/domain, không tạo chứng chỉ công khai, không push hoặc merge.

## Review và quyết định triển khai

Review ở `343c555` có 5 phát hiện Important, không có Critical. Đã xử lý cả 5:

1. Đặt project `ecotrace-production`, kiểm tra volume namespace để tránh dùng nhầm dữ liệu dev.
2. AI `.dockerignore` loại env, SQLite, cache, output và dữ liệu dev khỏi image. Test build bằng context giả xác nhận hành vi COPY thực tế.
3. Compose chỉ quảng bá S3, bỏ lựa chọn local và volume local chưa được provision quyền ghi/public URL. Guard cho JAR chạy local vẫn bắt buộc cả hai secret. Nếu cần Compose local phải bổ sung public URL và quyền ghi trước khi bật.
4. Guard nhận diện whitespace bằng cả Character.isWhitespace và Character.isSpaceChar, không sửa byte secret hợp lệ.
5. Smoke test dùng listener/marker khác nhau cho backend/frontend và SPA fallback thật; mutation kiểm tra được upstream đảo.

Minor duy nhất là backlog chưa cập nhật ở thời điểm review; đã cập nhật cùng báo cáo này. Không còn minor để hoãn.

Điều chỉnh quy trình: dùng một ledger chung cho ba subplan và lệnh PowerShell tương đương các helper bash khi umbrella không có task đánh số; không ảnh hưởng hành vi sản phẩm. Stub test ban đầu sai cổng backend được sửa về hợp đồng thật; sau review đã thay bằng fixture phân biệt dịch vụ. Nếu chọn sai cách ghi ledger chỉ ảnh hưởng khả năng tiếp tục công việc; không thay đổi dữ liệu runtime.

Các phần reviewer không đánh giá được giữ đúng phạm vi: DNS/certificate/firewall/renewal công khai chờ VPS; S3 endpoint ngoài Docker/CORS/CSP chờ thiết kế triển khai storage; persistence/proof/browser verification thuộc G2–G4. Executor trực tiếp kiểm chứng toàn bộ Maven suite.

## Phần còn lại

K1 chỉ được đổi `[x]` sau nghiệm thu domain/certificate/redirect/login/API/QR/renewal thật. S3 URL nội bộ không dùng được ngoài VPS; giải quyết public storage endpoint và quyền truy cập trước go-live đầy đủ. Hộ chiếu hiện chưa có Merkle root đã ký: phần đó thuộc G2.
