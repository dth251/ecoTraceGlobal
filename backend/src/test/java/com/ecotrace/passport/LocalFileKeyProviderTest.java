package com.ecotrace.passport;

import com.ecotrace.passport.signing.LocalFileKeyProvider;
import com.ecotrace.passport.signing.SigningKeyProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** K3: khóa trong file giữ nguyên mã khóa sau khi khởi động lại; chữ ký kèm mã khóa xác minh đúng khóa. */
class LocalFileKeyProviderTest {

    @Test
    void keyFileKeepsTheSameKeyIdAcrossRestarts(@TempDir Path dir) {
        String path = dir.resolve("key.txt").toString();
        LocalFileKeyProvider first = LocalFileKeyProvider.fromPath(path);
        LocalFileKeyProvider restarted = LocalFileKeyProvider.fromPath(path);
        assertThat(first.currentKeyId()).startsWith("local:").hasSize("local:".length() + 16);
        assertThat(restarted.currentKeyId()).isEqualTo(first.currentKeyId());

        SigningKeyProvider.Signed signed = first.sign("payload".getBytes());
        assertThat(new SigningService(restarted).verify("payload", signed.signatureBase64(), signed.keyId())).isTrue();
    }

    @Test
    void unknownKeyIdIsRejectedButLegacyPassportsUseTheCurrentKey() {
        SigningService signing = new SigningService(LocalFileKeyProvider.ephemeral());
        var signed = signing.signWithKeyId("{\"a\":1}");
        assertThat(signed.keyId()).isEqualTo(signing.currentKeyId());
        assertThat(signing.verify("{\"a\":1}", signed.signatureBase64(), null)).isTrue();            // hộ chiếu cũ
        assertThat(signing.verify("{\"a\":1}", signed.signatureBase64(), "local:0000000000000000")).isFalse();
        assertThat(signing.verify("{\"a\":2}", signed.signatureBase64(), signed.keyId())).isFalse();
    }
}
