package com.ecotrace.organization.domain;

/** Chỉ số định mức dùng để đối chiếu chéo số liệu của nhà máy. */
public enum NormMetric {
    /** Tỷ lệ hao hụt nguyên liệu (%): nguyên liệu vào ≈ sản phẩm ra ÷ (1 − hao hụt). */
    MATERIAL_LOSS_PCT("%"),
    /** Điện năng tiêu thụ trên mỗi tấn sản phẩm. */
    ELECTRICITY_KWH_PER_T("kWh/t");

    private final String unit;

    NormMetric(String unit) {
        this.unit = unit;
    }

    public String getUnit() {
        return unit;
    }
}
