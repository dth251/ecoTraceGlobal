package com.ecotrace.reconciliation;

import com.ecotrace.organization.domain.Industry;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Kết quả tất cả kiểm tra của một kỳ. Trạng thái chung: FAILED nếu có kiểm tra FAILED, rồi tới WARNING, PASSED. */
public record ReconciliationReport(
        UUID periodId,
        Industry industry,
        CheckStatus status,
        int passed,
        int warnings,
        int failed,
        int skipped,
        List<CheckResult> checks,
        Instant checkedAt) {

    public static ReconciliationReport of(UUID periodId, Industry industry, List<CheckResult> checks) {
        int passed = count(checks, CheckStatus.PASSED);
        int warnings = count(checks, CheckStatus.WARNING);
        int failed = count(checks, CheckStatus.FAILED);
        int skipped = count(checks, CheckStatus.SKIPPED);
        CheckStatus status = failed > 0 ? CheckStatus.FAILED
                : warnings > 0 ? CheckStatus.WARNING
                : passed > 0 ? CheckStatus.PASSED
                : CheckStatus.SKIPPED;
        return new ReconciliationReport(periodId, industry, status, passed, warnings, failed, skipped, checks, Instant.now());
    }

    private static int count(List<CheckResult> checks, CheckStatus status) {
        return (int) checks.stream().filter(c -> c.status() == status).count();
    }
}
