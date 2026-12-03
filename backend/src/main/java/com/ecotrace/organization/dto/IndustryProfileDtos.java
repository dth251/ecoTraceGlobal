package com.ecotrace.organization.dto;

import com.ecotrace.organization.domain.Industry;
import com.ecotrace.organization.domain.NormMetric;
import com.ecotrace.organization.domain.OrgNormOverride;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/** DTO cho bước khai báo ngành và định mức khi Onboarding (B1). */
public final class IndustryProfileDtos {

    private IndustryProfileDtos() {
    }

    /** Một định mức doanh nghiệp tự khai. */
    public record NormValueDto(NormMetric metric, BigDecimal value, String unit, String note) {
        public static NormValueDto from(OrgNormOverride o) {
            return new NormValueDto(o.getMetric(), o.getValue(), o.getMetric().getUnit(), o.getNote());
        }
    }

    /** Ngành và các định mức doanh nghiệp đã tự khai; industry null nghĩa là chưa khai báo. */
    public record IndustryProfileDto(Industry industry, List<NormValueDto> norms) {
    }

    public record NormInput(
            @NotNull NormMetric metric,
            @NotNull @DecimalMin("0") BigDecimal value,
            @Size(max = 500) String note) {
    }

    /** Thay toàn bộ hồ sơ ngành: định mức không có trong danh sách sẽ bị xóa (quay về mặc định của ngành). */
    public record UpdateIndustryProfileRequest(
            @NotNull Industry industry,
            @Valid List<NormInput> norms) {
    }
}
