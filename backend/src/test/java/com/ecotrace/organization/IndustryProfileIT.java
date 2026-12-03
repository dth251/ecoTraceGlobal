package com.ecotrace.organization;

import com.ecotrace.auth.AuthController;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.organization.domain.Industry;
import com.ecotrace.organization.domain.NormMetric;
import com.ecotrace.organization.dto.IndustryProfileDtos.IndustryProfileDto;
import com.ecotrace.organization.dto.IndustryProfileDtos.NormInput;
import com.ecotrace.organization.dto.IndustryProfileDtos.UpdateIndustryProfileRequest;
import com.ecotrace.organization.service.IndustryProfileService;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import com.ecotrace.support.TestTenant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** B1: khai báo ngành và định mức khi Onboarding. */
class IndustryProfileIT extends PostgresIntegrationTestSupport {

    @Autowired
    private AuthController auth;
    @Autowired
    private IndustryProfileService service;

    @AfterEach
    void logout() {
        TestTenant.logout();
    }

    @Test
    void newOrganizationHasNoIndustryYet() {
        TestTenant.registerAndLogin(auth, "Xưởng mới");
        IndustryProfileDto profile = service.get();
        assertThat(profile.industry()).isNull();
        assertThat(profile.norms()).isEmpty();
    }

    @Test
    void savesIndustryAndReplacesNorms() {
        TestTenant.registerAndLogin(auth, "Xưởng may An Phát");
        service.update(new UpdateIndustryProfileRequest(Industry.TEXTILE, List.of(
                new NormInput(NormMetric.MATERIAL_LOSS_PCT, new BigDecimal("12"), "Hao hụt vải cắt"),
                new NormInput(NormMetric.ELECTRICITY_KWH_PER_T, new BigDecimal("2500"), null))));

        IndustryProfileDto updated = service.update(new UpdateIndustryProfileRequest(Industry.TEXTILE, List.of(
                new NormInput(NormMetric.MATERIAL_LOSS_PCT, new BigDecimal("10"), null))));

        assertThat(updated.industry()).isEqualTo(Industry.TEXTILE);
        assertThat(updated.norms()).singleElement().satisfies(n -> {
            assertThat(n.metric()).isEqualTo(NormMetric.MATERIAL_LOSS_PCT);
            assertThat(n.value()).isEqualByComparingTo("10");
            assertThat(n.unit()).isEqualTo("%");
        });
        assertThat(service.get().norms()).hasSize(1);
    }

    @Test
    void rejectsLossOfHundredPercentAndDuplicateMetrics() {
        TestTenant.registerAndLogin(auth, "Xưởng gỗ");
        assertThatThrownBy(() -> service.update(new UpdateIndustryProfileRequest(Industry.FURNITURE, List.of(
                new NormInput(NormMetric.MATERIAL_LOSS_PCT, new BigDecimal("100"), null)))))
                .isInstanceOf(ApiException.class).hasMessageContaining("below 100%");
        assertThatThrownBy(() -> service.update(new UpdateIndustryProfileRequest(Industry.FURNITURE, List.of(
                new NormInput(NormMetric.MATERIAL_LOSS_PCT, BigDecimal.ONE, null),
                new NormInput(NormMetric.MATERIAL_LOSS_PCT, BigDecimal.TEN, null)))))
                .isInstanceOf(ApiException.class).hasMessageContaining("only once");
    }

    @Test
    void organizationsDoNotSeeEachOthersNorms() {
        TestTenant.registerAndLogin(auth, "Nhà máy thép A");
        service.update(new UpdateIndustryProfileRequest(Industry.STEEL, List.of(
                new NormInput(NormMetric.ELECTRICITY_KWH_PER_T, new BigDecimal("450"), null))));
        TestTenant.registerAndLogin(auth, "Nhà máy thép B");
        assertThat(service.get().norms()).isEmpty();
    }
}
