package com.ecotrace.passport.signing;

import java.security.PublicKey;

/**
 * Nơi giữ khóa ký hộ chiếu (K3). Ứng dụng không cần biết khóa riêng nằm ở file hay ở KMS:
 * chỉ gửi dữ liệu cần ký và nhận về chữ ký kèm mã khóa đã dùng.
 */
public interface SigningKeyProvider {

    /** Chữ ký ECDSA P-256 dạng DER mã hóa Base64, kèm mã khóa (có phiên bản) để xác minh lại sau khi đổi khóa. */
    record Signed(String keyId, String signatureBase64) {
    }

    /** Mã khóa đang dùng để ký hộ chiếu mới. */
    String currentKeyId();

    Signed sign(byte[] data);

    /**
     * Khóa công khai của {@code keyId}; null nếu không biết khóa đó.
     * {@code keyId} null là hộ chiếu cũ cấp trước K3 (chưa lưu mã khóa): dùng khóa hiện tại.
     */
    PublicKey publicKey(String keyId);
}
