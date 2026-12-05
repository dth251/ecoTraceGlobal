# K2 Production Secrets Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Production dừng sớm khi JWT/S3 secret thiếu, rỗng hoặc dùng giá trị mẫu; dev tiếp tục hoạt động.

**Architecture:** Dùng EnvironmentPostProcessor sau khi Spring đọc config data, trước khi tạo bean/DB. Compose production độc lập bắt buộc env, khóa profile `prod`; backend kiểm tra giá trị thực tế để cả chạy JAR trực tiếp cũng được bảo vệ.

**Tech Stack:** Spring Boot 3.5, Java 21, JUnit 5, Docker Compose, Python stdlib unittest/subprocess.

**Spec:** [Thiết kế](../specs/2026-12-05-k1-k2-g1-design.md), mục 5; [ràng buộc chung](2026-12-05-k1-k2-g1.md).

## Global Constraints

- "Log chỉ ghi tên biến và lý do, không ghi giá trị."
- "Giữ kiểm tra JWT tối thiểu 32 byte hiện có; không tự trim hoặc sửa giá trị secret hợp lệ."
- Từ chối chính xác JWT `change-me-at-least-32-characters-long!!`, S3 `change-me` và `minioadmin`; không tự đặt ngưỡng entropy.
- Production yêu cầu cả hai secret kể cả local storage. Không sửa defaults development.

## Review Focus

- Whitespace-only phải thất bại dù dài hơn 32 byte (Task 1).
- `prod,dev` vẫn bật kiểm tra (Task 1).
- Thông báo/cause không lộ secret khi placeholder không resolve hoặc dữ liệu sai (Task 1).
- `--env-file` không được ngầm dùng `.env` dev làm đầu vào (Task 2).
- Compose production không publish các cổng kế thừa từ dev (Task 2).

## Task 1: Kiểm tra trước khi khởi tạo application context

**Files:** Create `backend/src/main/java/com/ecotrace/config/ProductionSecretsEnvironmentPostProcessor.java`, `backend/src/main/resources/META-INF/spring.factories`, `backend/src/test/java/com/ecotrace/config/ProductionSecretsEnvironmentPostProcessorTest.java`. Nếu `spring.factories` tồn tại ở thời điểm thực thi thì merge, không ghi đè.

**Interfaces:** Consumes `ConfigurableEnvironment` sau ConfigData; produces `postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application)` và `getOrder()` (sau `ConfigDataEnvironmentPostProcessor.ORDER`). Đọc effective `app.jwt.secret`, `app.storage.secret-key`; thiếu/unresolved placeholder thành lỗi chỉ chứa tên `JWT_SECRET`/`S3_SECRET_KEY`. Kiểm tra dùng `Profiles.of("prod")`, không so sánh riêng profile đầu tiên.

- [ ] Viết parameterized tests với `MockEnvironment` cho từng biến: null/unresolved placeholder, `""`, `"   "`, giá trị mẫu; JWT 31 ASCII byte bị từ chối, 32 byte hợp lệ đi qua. Mỗi lỗi assert tên biến có trong message, giá trị thử không có trong exception/cause. Test giữ nguyên secret hợp lệ có khoảng trắng bên trong.
- [ ] Test profile `dev` bỏ qua guard; `prod,dev` phải kiểm tra. Có smoke test khởi động SpringApplication tối giản dùng config data thật và DB URL không thể kết nối: thiếu secret phải lỗi secret trước DB; xác nhận processor được đăng ký qua `spring.factories`, không chỉ gọi trực tiếp trong mọi test.
- [ ] Chạy `.\mvnw.cmd -Dtest=ProductionSecretsEnvironmentPostProcessorTest test`; kỳ vọng FAIL vì processor chưa có/guard chưa hoạt động.
- [ ] Cài processor tối thiểu, không thêm dependency; dùng effective property, chuyển lỗi resolve thành message an toàn không đính kèm cause có giá trị. Đăng ký processor bằng cơ chế Spring Boot hiện có; giữ nguyên `JwtProperties` dev behavior.
- [ ] Chạy lại lệnh trên, kỳ vọng PASS; chạy `.\mvnw.cmd test` để xác nhận dev/unit test hiện có không hỏng.
- [ ] Stage đúng các file Task 1; commit `feat(backend): K2 validate production secrets before startup`.

## Task 2: Compose production và hướng dẫn cấu hình

**Files:** Create `docker-compose.prod.yml`, `.env.production.example`, `scripts/test_production_config.py`, `docs/production-deployment.md`; modify `.gitignore`. K1 sẽ mở rộng Compose/runbook này, không tạo Compose production thứ hai.

**Interfaces:** Compose chạy độc lập bằng `docker compose --env-file <file> -f docker-compose.prod.yml ...`; service tên `backend`, `frontend`, `postgres`, `minio`, `minio-init`, `ai-service` để K1 sử dụng. Không có host ports cho các service này. Required JWT/S3 dùng `${JWT_SECRET:?JWT_SECRET is required}` và `${S3_SECRET_KEY:?S3_SECRET_KEY is required}`. `SPRING_PROFILES_ACTIVE: prod` là literal.

- [ ] Viết `unittest` trong script (stdlib) tạo env file thử bằng TemporaryDirectory, dọn các env trùng tên trong subprocess để kết quả không phụ thuộc máy. Với unset/rỗng từng secret: `docker compose ... config --quiet` exit != 0; env giả hợp lệ exit 0. Không đọc/in `.env` thật; các command test không chạy container production.
- [ ] Chạy `python scripts/test_production_config.py`; kỳ vọng FAIL vì chưa có Compose production. Thiếu Docker CLI phải báo prerequisite rõ ràng, không diễn giải là kiểm thử đạt.
- [ ] Tạo Compose độc lập theo cấu trúc dev nhưng bỏ mọi fallback secret production và host ports; truyền DB credentials bắt buộc, bật storage s3 mặc định, nối AI URL nội bộ. Giữ volume dữ liệu; `minio-init` nhận env thật được truyền tường minh, không fallback `change-me`; account/bucket cùng cấu hình backend. AI giữ mock/model tùy cấu hình nhưng không mở cổng Streamlit.
- [ ] Truyền cấu hình signer của K3: `PASSPORT_SIGNER`, local persistent key path và mount read-only khi dùng local, các biến Vault hiện có khi dùng Vault. Không sinh key trong Compose. Runbook phân biệt hai chế độ và quyền đọc file của user `ecotrace`; không gọi chứng chỉ TLS là khóa ký hộ chiếu.
- [ ] Mở rộng test: parse `config --format json` với env thử, assert backend profile bằng `prod`, secret không fallback, danh sách ports của 6 service rỗng, minio-init có credential được truyền. Dùng `config --quiet` trong hướng dẫn vận hành với secret thật. File mẫu để placeholder không sử dụng được; `.gitignore` chỉ cho phép file mẫu mới.
- [ ] Chạy script PASS; kiểm tra `git diff --check`; commit `feat(infra): K2 add explicit production configuration`. K2 không cấp VPS/khóa/chứng chỉ thật.
