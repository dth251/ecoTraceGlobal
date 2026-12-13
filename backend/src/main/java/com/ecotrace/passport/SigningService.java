package com.ecotrace.passport;

import com.ecotrace.passport.signing.LocalFileKeyProvider;
import com.ecotrace.passport.signing.SigningKeyProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Ký số ECDSA P-256 và băm SHA-256 cho hộ chiếu xanh (mục 3.2, 10.2).
 * Khóa riêng nằm ở {@link SigningKeyProvider}: file cục bộ (dev) hoặc HashiCorp Vault (production, K3).
 * Mỗi chữ ký đi kèm mã khóa để hộ chiếu cũ vẫn xác minh được sau khi đổi khóa.
 */
@Service
public class SigningService {

    private final SigningKeyProvider keys;

    /** Khóa tạm trong bộ nhớ (test). */
    public SigningService() {
        this(LocalFileKeyProvider.ephemeral());
    }

    @Autowired
    public SigningService(SigningKeyProvider keys) {
        this.keys = keys;
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper CANONICAL = new com.fasterxml.jackson.databind.ObjectMapper()
            .configure(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
            .findAndRegisterModules();

    /** Dạng JSON chuẩn hóa (khóa sắp xếp) dùng để băm và ký payload; khi cấp hộ chiếu phải ký đúng dạng này để kiểm tra lại được. */
    public static String canonicalJson(java.util.Map<String, Object> payload) {
        try {
            return CANONICAL.writeValueAsString(payload);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Cannot canonicalize payload", e);
        }
    }

    /**
     * Chuẩn hóa payload qua một vòng JSON (số thập phân thành dạng sẽ đọc lại từ cột JSONB) trước khi ký,
     * để payload đọc lại từ database cho ra đúng chuỗi đã ký.
     */
    @SuppressWarnings("unchecked")
    public static java.util.Map<String, Object> normalize(java.util.Map<String, Object> payload) {
        try {
            return CANONICAL.readValue(CANONICAL.writeValueAsString(payload), java.util.LinkedHashMap.class);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Cannot normalize payload", e);
        }
    }

    public String sha256Hex(String canonicalJson) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonicalJson.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Ký bằng khóa hiện tại; trả chữ ký và mã khóa cần lưu cùng hộ chiếu. */
    public SigningKeyProvider.Signed signWithKeyId(String canonicalJson) {
        return keys.sign(canonicalJson.getBytes(StandardCharsets.UTF_8));
    }

    /** Chữ ký (Base64) bằng khóa hiện tại, không kèm mã khóa. */
    public String sign(String canonicalJson) {
        return signWithKeyId(canonicalJson).signatureBase64();
    }

    public String currentKeyId() {
        return keys.currentKeyId();
    }

    public boolean verifyPayload(java.util.Map<String, Object> payload, String hash, String signature, String keyId, String publicCode) {
        try {
            Object schema=payload.get("schemaVersion");
            if(schema!=null&&!java.util.Set.of(1,2,3).contains(schema))return false;
            if ((java.util.Objects.equals(schema, 2)||java.util.Objects.equals(schema,3))
                    && (!(payload.get("publicCode") instanceof String signedCode) || !signedCode.equals(publicCode))) return false;
            String canonical = canonicalJson(payload);
            return hash != null && sha256Hex(canonical).equals(hash.trim()) && verify(canonical, signature, keyId);
        } catch (RuntimeException exception) { return false; }
    }

    /** Xác minh bằng khóa hiện tại (hộ chiếu cấp trước K3 chưa lưu mã khóa). */
    public boolean verify(String canonicalJson, String signatureBase64) {
        return verify(canonicalJson, signatureBase64, null);
    }

    /** Xác minh bằng đúng khóa đã ký ({@code keyId}); khóa không còn biết thì coi là không hợp lệ. */
    public boolean verify(String canonicalJson, String signatureBase64, String keyId) {
        try {
            PublicKey publicKey = keys.publicKey(keyId);
            if (publicKey == null) return false;
            Signature sig = Signature.getInstance("SHA256withECDSA");
            sig.initVerify(publicKey);
            sig.update(canonicalJson.getBytes(StandardCharsets.UTF_8));
            return sig.verify(Base64.getDecoder().decode(signatureBase64));
        } catch (GeneralSecurityException | IllegalArgumentException | IllegalStateException e) {
            return false;
        }
    }
}
