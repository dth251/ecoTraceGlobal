package com.ecotrace.reconciliation;

import com.ecotrace.auth.AuthController;
import com.ecotrace.organization.domain.Industry;
import com.ecotrace.organization.domain.NormMetric;
import com.ecotrace.organization.dto.IndustryProfileDtos.NormInput;
import com.ecotrace.organization.dto.IndustryProfileDtos.UpdateIndustryProfileRequest;
import com.ecotrace.organization.service.IndustryProfileService;
import com.ecotrace.reconciliation.EffectiveNorms.Origin;
import com.ecotrace.reconciliation.domain.ThresholdKey;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import com.ecotrace.support.TestTenant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** B2: định mức mặc định theo ngành, ưu tiên định mức tự khai, ngưỡng kiểm tra. */
class EffectiveNormsIT extends PostgresIntegrationTestSupport {

    @Autowired
    private AuthController auth;
    @Autowired
    private IndustryProfileService profiles;
    @Autowired
    private NormService norms;

    @AfterEach
    void logout() {
        TestTenant.logout();
    }

    @Test
    void organizationWithoutIndustryHasNoNormsButHasDefaultThresholds() {
        UUID org = TestTenant.registerAndLogin(auth, "Chưa khai ngành").organizationId();
        EffectiveNorms effective = norms.effectiveNorms(org);
        assertThat(effective.industry()).isNull();
        assertThat(effective.norms()).isEmpty();
        assertThat(effective.threshold(ThresholdKey.SHIPMENT_DATE_WINDOW_DAYS)).isEqualByComparingTo("30");
    }

    @Test
    void usesIndustryDefaultsForEachPilotIndustry() {
        for (Industry industry : List.of(Industry.STEEL, Industry.TEXTILE, Industry.FURNITURE)) {
            UUID org = TestTenant.registerAndLogin(auth, "DN " + industry).organizationId();
            profiles.update(new UpdateIndustryProfileRequest(industry, List.of()));
            EffectiveNorms effective = norms.effectiveNorms(org);
            assertThat(effective.norms()).containsKeys(NormMetric.MATERIAL_LOSS_PCT, NormMetric.ELECTRICITY_KWH_PER_T);
            assertThat(effective.norm(NormMetric.ELECTRICITY_KWH_PER_T).orElseThrow().origin())
                    .isEqualTo(Origin.INDUSTRY_DEFAULT);
            assertThat(effective.norm(NormMetric.ELECTRICITY_KWH_PER_T).orElseThrow().assumption()).isTrue();
        }
    }

    @Test
    void organizationOverrideWinsAndGetsToleranceBand() {
        UUID org = TestTenant.registerAndLogin(auth, "Thép tự khai").organizationId();
        profiles.update(new UpdateIndustryProfileRequest(Industry.STEEL, List.of(
                new NormInput(NormMetric.ELECTRICITY_KWH_PER_T, new BigDecimal("500"), "Đo theo đồng hồ riêng"))));
        EffectiveNorms.NormRange electricity = norms.effectiveNorms(org).norm(NormMetric.ELECTRICITY_KWH_PER_T).orElseThrow();
        assertThat(electricity.origin()).isEqualTo(Origin.ORGANIZATION);
        assertThat(electricity.min()).isEqualByComparingTo("400");   // 500 − 20%
        assertThat(electricity.max()).isEqualByComparingTo("600");   // 500 + 20%
        assertThat(electricity.source()).isEqualTo("Đo theo đồng hồ riêng");
        // Định mức không tự khai vẫn lấy theo ngành
        assertThat(norms.effectiveNorms(org).norm(NormMetric.MATERIAL_LOSS_PCT).orElseThrow().origin())
                .isEqualTo(Origin.INDUSTRY_DEFAULT);
    }
}
