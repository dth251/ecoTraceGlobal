package com.ecotrace.reconciliation;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Kết quả một kiểm tra: giá trị kỳ vọng, giá trị thực tế và các hoạt động/chứng từ liên quan để người dùng bấm vào xem.
 * {@code details} chứa số liệu thô để giao diện và AI service (B7) tự diễn giải.
 */
public record CheckResult(
        String code,
        CheckStatus status,
        String message,
        String messageEn,
        BigDecimal expected,
        BigDecimal actual,
        String unit,
        Map<String, Object> details,
        List<UUID> activityIds,
        List<UUID> documentIds) {

    public static CheckResult skipped(String code, String message, String messageEn) {
        return new CheckResult(code, CheckStatus.SKIPPED, message, messageEn, null, null, null, Map.of(), List.of(), List.of());
    }
}
