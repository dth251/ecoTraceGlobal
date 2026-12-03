package com.ecotrace.organization.domain;

/** Ngành thí điểm của doanh nghiệp: quyết định định mức mặc định dùng cho kiểm tra đối chiếu chéo. */
public enum Industry {
    /** Thép, nhôm và sản phẩm kim loại (thuộc phạm vi CBAM). */
    STEEL,
    /** Dệt may: sợi, vải, may mặc. */
    TEXTILE,
    /** Đồ gỗ: gỗ xẻ, ván, nội thất. */
    FURNITURE,
    /** Ngành khác: chưa có định mức mặc định, chỉ dùng định mức doanh nghiệp tự khai. */
    OTHER
}
