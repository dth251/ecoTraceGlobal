package com.ecotrace.passport.signing;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

/**
 * Khóa ký nằm trong file (dev, demo) hoặc trong bộ nhớ (test). Đây là cách làm trước K3, giữ lại cho môi trường dev.
 * Mã khóa = "local:" + 16 ký tự đầu của SHA-256 khóa công khai.
 */
public class LocalFileKeyProvider implements SigningKeyProvider {

    private final KeyPair keyPair;
    private final String keyId;

    private LocalFileKeyProvider(KeyPair keyPair) {
        this.keyPair = keyPair;
        this.keyId = "local:" + fingerprint(keyPair.getPublic());
    }

    /** Khóa tạm trong bộ nhớ, mất khi khởi động lại (chỉ dùng cho test). */
    public static LocalFileKeyProvider ephemeral() {
        return new LocalFileKeyProvider(generateP256());
    }

    /** Có đường dẫn thì đọc khóa trong file (chưa có thì sinh và lưu lại); không có đường dẫn thì dùng khóa tạm. */
    public static LocalFileKeyProvider fromPath(String keyPath) {
        return keyPath == null || keyPath.isBlank() ? ephemeral() : new LocalFileKeyProvider(loadOrCreate(Path.of(keyPath)));
    }

    @Override
    public String currentKeyId() {
        return keyId;
    }

    @Override
    public Signed sign(byte[] data) {
        try {
            Signature sig = Signature.getInstance("SHA256withECDSA");
            sig.initSign(keyPair.getPrivate());
            sig.update(data);
            return new Signed(keyId, Base64.getEncoder().encodeToString(sig.sign()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Signing failed", e);
        }
    }

    @Override
    public PublicKey publicKey(String requestedKeyId) {
        return requestedKeyId == null || requestedKeyId.equals(keyId) ? keyPair.getPublic() : null;
    }

    static String fingerprint(PublicKey key) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getEncoded())).substring(0, 16);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static KeyPair loadOrCreate(Path path) {
        try {
            KeyFactory kf = KeyFactory.getInstance("EC");
            if (Files.exists(path)) {
                List<String> lines = Files.readAllLines(path);
                var priv = kf.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(lines.get(0).trim())));
                var pub = kf.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(lines.get(1).trim())));
                return new KeyPair(pub, priv);
            }
            KeyPair kp = generateP256();
            if (path.getParent() != null) Files.createDirectories(path.getParent());
            Files.write(path, List.of(Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded()),
                    Base64.getEncoder().encodeToString(kp.getPublic().getEncoded())));
            return kp;
        } catch (IOException | GeneralSecurityException | RuntimeException e) {
            throw new IllegalStateException("Cannot load or create passport signing key at " + path, e);
        }
    }

    private static KeyPair generateP256() {
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
            gen.initialize(new ECGenParameterSpec("secp256r1"));
            return gen.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot generate ECDSA P-256 key pair", e);
        }
    }
}
