package com.ecotrace.auth.recovery;

import java.time.Instant;
import java.util.UUID;

public record AccountToken(String hash, UUID userId, Purpose purpose, Instant expiresAt, Instant consumedAt) {
    public enum Purpose { RESET_PASSWORD, VERIFY_EMAIL }
}
