package com.ecotrace.reconciliation;

/** Một kiểm tra đối chiếu chéo viết bằng code xác định. AI chỉ giải thích kết quả, không quyết định (B7). */
public interface ReconciliationCheck {

    /** Mã ổn định, dùng cho giao diện, bản dịch và điều kiện cấp hộ chiếu. */
    String code();

    CheckResult run(ReconciliationContext context);
}
