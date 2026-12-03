package com.ecotrace.passport.signing;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * Chọn nơi giữ khóa ký hộ chiếu theo {@code app.passport.signer}:
 * {@code local} (mặc định, khóa trong file cho dev) hoặc {@code vault} (HashiCorp Vault Transit cho production).
 */
@Configuration
public class PassportSigningConfig {

    @Bean
    public SigningKeyProvider signingKeyProvider(
            @Value("${app.passport.signer:local}") String signer,
            @Value("${app.passport.signing-key-path:}") String keyPath,
            @Value("${app.passport.require-persistent-key:false}") boolean requirePersistentKey,
            @Value("${app.passport.vault.address:}") String vaultAddress,
            @Value("${app.passport.vault.token:}") String vaultToken,
            @Value("${app.passport.vault.mount:transit}") String vaultMount,
            @Value("${app.passport.vault.key-name:ecotrace-passport}") String vaultKeyName,
            RestClient.Builder restClient) {
        return switch (signer.trim().toLowerCase()) {
            case "local" -> {
                // Production: khóa tạm trong bộ nhớ sẽ mất khi khởi động lại, hộ chiếu đã cấp không xác minh được nữa
                if (requirePersistentKey && (keyPath == null || keyPath.isBlank())) {
                    throw new IllegalStateException("app.passport.signing-key-path (PASSPORT_SIGNING_KEY_PATH) is required "
                            + "when app.passport.signer=local in this environment; or use PASSPORT_SIGNER=vault");
                }
                yield LocalFileKeyProvider.fromPath(keyPath);
            }
            case "vault" -> new VaultTransitKeyProvider(restClient, vaultAddress, vaultToken, vaultMount, vaultKeyName);
            default -> throw new IllegalStateException("Unknown app.passport.signer: " + signer + " (use local or vault)");
        };
    }
}
