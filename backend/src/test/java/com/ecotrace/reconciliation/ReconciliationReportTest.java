package com.ecotrace.reconciliation;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ReconciliationReportTest {

    private static CheckResult result(CheckStatus status) {
        return new CheckResult("X", status, "", "", null, null, null, java.util.Map.of(), List.of(), List.of());
    }

    @Test
    void overallStatusTakesTheWorstResultAndIgnoresSkipped() {
        UUID period = UUID.randomUUID();
        assertThat(ReconciliationReport.of(period, null, List.of(result(CheckStatus.PASSED), result(CheckStatus.SKIPPED)))
                .status()).isEqualTo(CheckStatus.PASSED);
        assertThat(ReconciliationReport.of(period, null, List.of(result(CheckStatus.PASSED), result(CheckStatus.WARNING)))
                .status()).isEqualTo(CheckStatus.WARNING);
        ReconciliationReport failed = ReconciliationReport.of(period, null,
                List.of(result(CheckStatus.WARNING), result(CheckStatus.FAILED), result(CheckStatus.SKIPPED)));
        assertThat(failed.status()).isEqualTo(CheckStatus.FAILED);
        assertThat(failed.failed()).isEqualTo(1);
        assertThat(failed.warnings()).isEqualTo(1);
        assertThat(failed.skipped()).isEqualTo(1);
    }

    @Test
    void reportWithOnlySkippedChecksIsSkipped() {
        assertThat(ReconciliationReport.of(UUID.randomUUID(), null, List.of(result(CheckStatus.SKIPPED))).status())
                .isEqualTo(CheckStatus.SKIPPED);
        assertThat(ReconciliationReport.of(UUID.randomUUID(), null, List.of()).status()).isEqualTo(CheckStatus.SKIPPED);
    }
}
