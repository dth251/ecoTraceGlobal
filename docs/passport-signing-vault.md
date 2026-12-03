# Ký hộ chiếu bằng HashiCorp Vault (K3)

Khóa riêng ký hộ chiếu nằm trong Vault (Transit secrets engine), không bao giờ rời Vault. Backend gửi dữ liệu cần ký và nhận về chữ ký. Mỗi hộ chiếu lưu mã khóa có phiên bản (cột `passport.key_id`, ví dụ `vault:ecotrace-passport:v2`), nên sau khi đổi khóa hộ chiếu cũ vẫn xác minh được.

## Chọn cách ký

| Biến môi trường | Ý nghĩa | Mặc định |
| --- | --- | --- |
| `PASSPORT_SIGNER` | `local`: khóa trong file (dev); `vault`: HashiCorp Vault | `local` |
| `PASSPORT_SIGNING_KEY_PATH` | File khóa khi `PASSPORT_SIGNER=local`; production bắt buộc có | `./data/passport-signing-key.txt` (dev) |
| `VAULT_ADDR` | Địa chỉ Vault, ví dụ `https://vault.internal:8200` | – |
| `VAULT_TOKEN` | Token chỉ có quyền ký và đọc khóa (xem chính sách bên dưới) | – |
| `VAULT_TRANSIT_MOUNT` | Đường dẫn Transit engine | `transit` |
| `VAULT_PASSPORT_KEY` | Tên khóa | `ecotrace-passport` |

Khi `PASSPORT_SIGNER=vault`, backend kiểm tra kết nối và loại khóa ngay lúc khởi động; sai thì dừng hẳn, không chạy với khóa tạm.

## Chạy thử trên máy

```bash
docker run -d --name vault -p 8200:8200 -e VAULT_DEV_ROOT_TOKEN_ID=root hashicorp/vault:1.17
export VAULT_ADDR=http://localhost:8200 VAULT_TOKEN=root
vault secrets enable transit
vault write -f transit/keys/ecotrace-passport type=ecdsa-p256
PASSPORT_SIGNER=vault ./mvnw spring-boot:run
```

Chế độ dev của Vault lưu trong bộ nhớ, chỉ dùng để thử. Production dùng Vault có lưu trữ bền và token riêng.

## Chính sách quyền tối thiểu cho backend

```hcl
path "transit/sign/ecotrace-passport/*" { capabilities = ["update"] }
path "transit/keys/ecotrace-passport"   { capabilities = ["read"] }
```

## Đổi khóa

```bash
vault write -f transit/keys/ecotrace-passport/rotate
```

- Hộ chiếu mới ký bằng phiên bản mới ngay, không cần khởi động lại backend.
- Hộ chiếu cũ xác minh bằng phiên bản đã ghi trong `key_id`. **Không** đặt `min_decryption_version` hay xóa phiên bản cũ khi còn hộ chiếu cần xác minh.

## Chuyển từ khóa trong file sang Vault

Hộ chiếu cấp trước K3 có `key_id` rỗng và được xác minh bằng khóa hiện tại. Nếu chuyển hẳn sang Vault, các hộ chiếu này sẽ báo chữ ký không hợp lệ vì khóa cũ nằm trong file. Cách xử lý: cấp lại các hộ chiếu còn hiệu lực sau khi chuyển, hoặc giữ `PASSPORT_SIGNER=local` cho tới khi cấp lại xong.

Test: `VaultTransitKeyProviderIT` chạy Vault thật trong Docker, ký, đổi khóa và xác minh lại hộ chiếu cũ.
