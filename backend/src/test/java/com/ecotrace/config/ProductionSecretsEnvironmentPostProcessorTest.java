package com.ecotrace.config;

import com.ecotrace.EcoTraceApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.*;

class ProductionSecretsEnvironmentPostProcessorTest {
    private static final String JWT = "test-only-0123456789-0123456789-0123456789";

    private MockEnvironment environment() {
        var env = new MockEnvironment().withProperty("app.jwt.secret", JWT)
                .withProperty("app.storage.secret-key", "test-storage-password");
        env.setActiveProfiles("prod");
        return env;
    }

    private void check(MockEnvironment env) {
        new ProductionSecretsEnvironmentPostProcessor().postProcessEnvironment(env, new SpringApplication());
    }

    @ParameterizedTest @NullAndEmptySource
    @ValueSource(strings = {"   ", "                                ", "change-me-at-least-32-characters-long!!", "short", "${MISSING_SECRET}"})
    void rejectsInvalidJwtWithoutEchoingIt(String value) {
        var env = environment();
        if (value == null) env.getPropertySources().remove("mockProperties");
        else env.setProperty("app.jwt.secret", value);
        var error = catchThrowable(() -> check(env));
        assertThat(error).isInstanceOf(IllegalStateException.class).hasMessageContaining("JWT_SECRET");
        assertThat(error.getCause()).isNull();
        if (value != null && !value.isBlank()) assertThat(error.getMessage()).doesNotContain(value);
    }

    @ParameterizedTest @NullAndEmptySource
    @ValueSource(strings = {"   ", "change-me", "minioadmin", "${MISSING_STORAGE}"})
    void rejectsInvalidStorageEvenWhenLocal(String value) {
        var env = environment().withProperty("app.storage.type", "local");
        if (value == null) {
            env = new MockEnvironment().withProperty("app.jwt.secret", JWT);
            env.setActiveProfiles("prod");
        } else env.setProperty("app.storage.secret-key", value);
        var checked = env;
        assertThatThrownBy(() -> check(checked)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("S3_SECRET_KEY").hasNoCause();
    }

    @Test void validatesMixedProfiles() {
        var env = environment().withProperty("app.jwt.secret", "short");
        env.setActiveProfiles("prod", "dev");
        assertThatThrownBy(() -> check(env)).hasMessageContaining("JWT_SECRET");
    }

    @Test void devStillWorksAndValidSecretIsNotModified() {
        var env = new MockEnvironment(); env.setActiveProfiles("dev");
        assertThatCode(() -> check(env)).doesNotThrowAnyException();
        var valid = environment().withProperty("app.jwt.secret", "0123456789 12345678901234567890123");
        assertThatCode(() -> check(valid)).doesNotThrowAnyException();
        assertThat(valid.getProperty("app.jwt.secret")).isEqualTo("0123456789 12345678901234567890123");
    }

    @Test void enforcesByteBoundary() {
        assertThatThrownBy(() -> check(environment().withProperty("app.jwt.secret", "a".repeat(31))))
                .hasMessageContaining("JWT_SECRET");
        assertThatCode(() -> check(environment().withProperty("app.jwt.secret", "a".repeat(32))))
                .doesNotThrowAnyException();
    }

    @Test void rejectsUnicodeWhitespaceOnlySecretsWithoutModifyingRealSecrets() {
        for (String blank : new String[] {"\u00a0".repeat(32), "\u2007".repeat(32), "\u202f".repeat(32),
                " \t\u00a0\u2007\u202f".repeat(10)}) {
            assertThatThrownBy(() -> check(environment().withProperty("app.jwt.secret", blank)))
                    .hasMessageContaining("JWT_SECRET");
            assertThatThrownBy(() -> check(environment().withProperty("app.storage.secret-key", blank)))
                    .hasMessageContaining("S3_SECRET_KEY");
        }
    }

    @Test void registeredProcessorRejectsBeforeDatabaseStarts() {
        var application = new SpringApplication(EcoTraceApplication.class);
        application.setLogStartupInfo(false);
        assertThatThrownBy(() -> application.run("--spring.profiles.active=prod",
                "--app.jwt.secret=", "--DB_URL=jdbc:postgresql://127.0.0.1:1/unreachable"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("JWT_SECRET");
    }
}
