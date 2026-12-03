package com.ecotrace.passport.signing;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * K3 – Ký hộ chiếu bằng HashiCorp Vault (Transit secrets engine). Khóa riêng không bao giờ rời Vault:
 * ứng dụng gửi dữ liệu cần ký, Vault trả chữ ký. Khóa phải là loại {@code ecdsa-p256}.
 * <p>
 * Đổi khóa: {@code vault write -f transit/keys/<tên>/rotate}. Hộ chiếu mới ký bằng phiên bản mới;
 * hộ chiếu cũ vẫn xác minh được vì mã khóa lưu kèm phiên bản và Vault giữ khóa công khai của các phiên bản cũ.
 * Mã khóa có dạng {@code vault:<tên khóa>:v<phiên bản>}.
 */
public class VaultTransitKeyProvider implements SigningKeyProvider {

    private static final Pattern VAULT_SIGNATURE = Pattern.compile("^vault:v(\\d+):(.+)$");

    private final RestClient http;
    private final String mount;
    private final String keyName;
    private final Map<Integer, PublicKey> publicKeys = new ConcurrentHashMap<>();
    private volatile int latestVersion;

    public VaultTransitKeyProvider(RestClient.Builder builder, String address, String token, String mount, String keyName) {
        if (address == null || address.isBlank() || token == null || token.isBlank()) {
            throw new IllegalStateException("Vault signer needs app.passport.vault.address and app.passport.vault.token");
        }
        this.http = builder.baseUrl(address.replaceAll("/+$", ""))
                .defaultHeader("X-Vault-Token", token)
                .build();
        this.mount = mount == null || mount.isBlank() ? "transit" : mount;
        this.keyName = keyName;
        refreshKeys();   // kiểm tra kết nối và loại khóa ngay khi khởi động
    }

    @Override
    public String currentKeyId() {
        return keyId(latestVersion);
    }

    @Override
    public Signed sign(byte[] data) {
        Map<?, ?> body;
        try {
            body = http.post().uri("/v1/{mount}/sign/{key}/sha2-256", mount, keyName)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("input", Base64.getEncoder().encodeToString(data), "marshaling_algorithm", "asn1"))
                    .retrieve().body(Map.class);
        } catch (RestClientException e) {
            throw new IllegalStateException("Vault signing failed for key " + keyName, e);
        }
        String vaultSignature = String.valueOf(((Map<?, ?>) body.get("data")).get("signature"));
        Matcher m = VAULT_SIGNATURE.matcher(vaultSignature);
        if (!m.matches()) {
            throw new IllegalStateException("Unexpected Vault signature format");
        }
        int version = Integer.parseInt(m.group(1));
        if (version > latestVersion) latestVersion = version;
        return new Signed(keyId(version), m.group(2));
    }

    @Override
    public PublicKey publicKey(String requestedKeyId) {
        Integer version = requestedKeyId == null ? Integer.valueOf(latestVersion) : versionOf(requestedKeyId);
        if (version == null) return null;
        PublicKey key = publicKeys.get(version);
        if (key == null) {
            refreshKeys();   // khóa vừa được đổi ở Vault sau khi ứng dụng khởi động
            key = publicKeys.get(version);
        }
        return key;
    }

    private String keyId(int version) {
        return "vault:" + keyName + ":v" + version;
    }

    private Integer versionOf(String keyId) {
        String prefix = "vault:" + keyName + ":v";
        if (!keyId.startsWith(prefix)) return null;
        try {
            return Integer.parseInt(keyId.substring(prefix.length()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private synchronized void refreshKeys() {
        Map<String, Object> data;
        try {
            Map<?, ?> body = http.get().uri("/v1/{mount}/keys/{key}", mount, keyName).retrieve().body(Map.class);
            data = (Map<String, Object>) body.get("data");
        } catch (RestClientException e) {
            throw new IllegalStateException("Cannot read Vault transit key " + mount + "/" + keyName, e);
        }
        if (!"ecdsa-p256".equals(data.get("type"))) {
            throw new IllegalStateException("Vault key " + keyName + " must be of type ecdsa-p256, got " + data.get("type"));
        }
        Map<String, Map<String, Object>> keys = (Map<String, Map<String, Object>>) data.get("keys");
        keys.forEach((version, info) -> publicKeys.put(Integer.parseInt(version), parsePem(String.valueOf(info.get("public_key")))));
        latestVersion = ((Number) data.getOrDefault("latest_version", keys.size())).intValue();
    }

    private static PublicKey parsePem(String pem) {
        try {
            String b64 = pem.replaceAll("-----(BEGIN|END) PUBLIC KEY-----", "").replaceAll("\\s", "");
            return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(b64)));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Cannot parse Vault public key", e);
        }
    }
}
