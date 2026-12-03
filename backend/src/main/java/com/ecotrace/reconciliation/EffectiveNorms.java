package com.ecotrace.reconciliation;

import com.ecotrace.organization.domain.Industry;
import com.ecotrace.organization.domain.NormMetric;
import com.ecotrace.reconciliation.domain.ThresholdKey;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

/**
 * Định mức và ngưỡng áp dụng cho một doanh nghiệp: định mức tự khai (B1) được ưu tiên,
 * thiếu thì lấy định mức mặc định của ngành (B2). Thiếu cả hai thì kiểm tra liên quan trả SKIPPED.
 */
public record EffectiveNorms(Industry industry, Map<NormMetric, NormRange> norms, Map<ThresholdKey, BigDecimal> thresholds) {

    public enum Origin { ORGANIZATION, INDUSTRY_DEFAULT }

    /** Khoảng định mức: kiểm tra so số thực tế với [min, max], mức thường gặp dùng để tính kỳ vọng. */
    public record NormRange(BigDecimal min, BigDecimal typical, BigDecimal max, String unit, Origin origin,
                            String source, boolean assumption) {
    }

    public Optional<NormRange> norm(NormMetric metric) {
        return Optional.ofNullable(norms.get(metric));
    }

    public BigDecimal threshold(ThresholdKey key) {
        return thresholds.getOrDefault(key, key.getFallback());
    }
}
