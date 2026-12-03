package com.ecotrace.passport;

import com.ecotrace.passport.signing.VaultTransitKeyProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** K3: ký hộ chiếu bằng HashiCorp Vault thật (chế độ dev trong Docker), đổi khóa mà hộ chiếu cũ vẫn xác minh được. */
@Testcontainers(disabledWithoutDocker = true)
class VaultTransitKeyProviderIT {

    private static final String TOKEN = "root";

    @Container
    static final GenericContainer<?> VAULT = new GenericContainer<>("hashicorp/vault:1.17")
            .withEnv("VAULT_DEV_ROOT_TOKEN_ID", TOKEN)
            .withEnv("VAULT_DEV_LISTEN_ADDRESS", "0.0.0.0:8200")
            .withEnv("SKIP_SETCAP", "true")
            .withExposedPorts(8200)
            .waitingFor(Wait.forHttp("/v1/sys/health").forStatusCode(200));

    private static String address;
    private static RestClient admin;

    @BeforeAll
    static void enableTransit() {
        address = "http://" + VAULT.getHost() + ":" + VAULT.getMappedPort(8200);
        admin = RestClient.builder().baseUrl(address).defaultHeader("X-Vault-Token", TOKEN).build();
        admin.post().uri("/v1/sys/mounts/transit").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("type", "transit")).retrieve().toBodilessEntity();
        createKey("ecotrace-passport", "ecdsa-p256");
        createKey("wrong-type", "aes256-gcm96");
    }

    private static void createKey(String name, String type) {
        admin.post().uri("/v1/transit/keys/{name}", name).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("type", type)).retrieve().toBodilessEntity();
    }

    private static VaultTransitKeyProvider provider(String keyName) {
        return new VaultTransitKeyProvider(RestClient.builder(), address, TOKEN, "transit", keyName);
    }

    @Test
    void signsInVaultAndVerifiesLocallyEvenAfterKeyRotation() {
        SigningService signing = new SigningService(provider("ecotrace-passport"));
        String payload = "{\"publicCode\":\"ABC123\",\"totalPerUnit\":2.17}";

        var before = signing.signWithKeyId(payload);
        assertThat(before.keyId()).isEqualTo("vault:ecotrace-passport:v1");
        assertThat(signing.verify(payload, before.signatureBase64(), before.keyId())).isTrue();
        assertThat(signing.verify(payload.replace("2.17", "1.17"), before.signatureBase64(), before.keyId())).isFalse();

        admin.post().uri("/v1/transit/keys/ecotrace-passport/rotate").retrieve().toBodilessEntity();

        var after = signing.signWithKeyId(payload);
        assertThat(after.keyId()).isEqualTo("vault:ecotrace-passport:v2");
        assertThat(signing.verify(payload, after.signatureBase64(), after.keyId())).isTrue();
        // Hộ chiếu ký trước khi đổi khóa vẫn hợp lệ với đúng phiên bản khóa đã dùng
        assertThat(signing.verify(payload, before.signatureBase64(), before.keyId())).isTrue();
        assertThat(signing.verify(payload, before.signatureBase64(), after.keyId())).isFalse();
        // Một instance khởi động sau khi đổi khóa vẫn xác minh được hộ chiếu cũ
        assertThat(new SigningService(provider("ecotrace-passport"))
                .verify(payload, before.signatureBase64(), before.keyId())).isTrue();
    }

    @Test
    void refusesToStartWithAWrongKeyTypeOrMissingKey() {
        assertThatThrownBy(() -> provider("wrong-type")).hasMessageContaining("ecdsa-p256");
        assertThatThrownBy(() -> provider("does-not-exist")).isInstanceOf(IllegalStateException.class);
    }
}
