package com.ecotrace.reconciliation;

/** Kết quả một kiểm tra đối chiếu chéo. Chỉ FAILED chặn cấp hộ chiếu; SKIPPED là chưa đủ dữ liệu để kiểm tra. */
public enum CheckStatus {
    PASSED,
    WARNING,
    FAILED,
    SKIPPED
}
