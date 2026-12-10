package com.ecotrace.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Profiles;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Validate before bean construction: missing secrets must not be masked by database failures. */
public final class ProductionSecretsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {
    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!environment.acceptsProfiles(Profiles.of("prod"))) return;
        String jwt = require(environment, "app.jwt.secret", "JWT_SECRET",
                Set.of("change-me-at-least-32-characters-long!!"));
        if (jwt.getBytes(StandardCharsets.UTF_8).length < 32)
            throw new IllegalStateException("JWT_SECRET must contain at least 32 bytes in production");
        require(environment, "app.storage.secret-key", "S3_SECRET_KEY", Set.of("change-me", "minioadmin"));
    }

    private static String require(ConfigurableEnvironment env, String property, String name, Set<String> samples) {
        String value;
        try {
            value = env.getProperty(property);
        } catch (IllegalArgumentException ex) {
            // Placeholder errors may embed configuration values: do not retain the cause.
            throw new IllegalStateException(name + " must be configured in production");
        }
        if (value == null || value.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))
                || samples.contains(value))
            throw new IllegalStateException(name + " must be nonblank and must not use a sample value in production");
        return value;
    }

    @Override public int getOrder() { return ConfigDataEnvironmentPostProcessor.ORDER + 1; }
}
