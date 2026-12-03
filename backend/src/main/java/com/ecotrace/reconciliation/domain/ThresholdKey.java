package com.ecotrace.reconciliation.domain;

import java.math.BigDecimal;

/** Ngưỡng của các kiểm tra đối chiếu chéo; giá trị mặc định dùng khi bảng reconciliation_threshold thiếu dòng. */
public enum ThresholdKey {
    /** Lệch cân bằng vật chất (%) vượt mức này thì cảnh báo. */
    MASS_BALANCE_TOLERANCE_PCT("15"),
    /** Lệch cân bằng vật chất (%) vượt mức này thì coi là sai số liệu. */
    MASS_BALANCE_FAIL_PCT("40"),
    /** Khoảng cho phép (%) quanh định mức điện doanh nghiệp tự khai. */
    ENERGY_OVERRIDE_TOLERANCE_PCT("20"),
    /** Vượt giới hạn trên (hoặc thấp hơn giới hạn dưới) bao nhiêu lần thì coi là sai số liệu. */
    ENERGY_FAIL_FACTOR("2"),
    /** Lệch khối lượng (%) cho phép khi ghép vận đơn với hóa đơn nguyên liệu. */
    SHIPMENT_WEIGHT_TOLERANCE_PCT("5"),
    /** Số ngày chênh tối đa giữa vận đơn và hóa đơn nguyên liệu. */
    SHIPMENT_DATE_WINDOW_DAYS("30");

    private final BigDecimal fallback;

    ThresholdKey(String fallback) {
        this.fallback = new BigDecimal(fallback);
    }

    public BigDecimal getFallback() {
        return fallback;
    }
}
