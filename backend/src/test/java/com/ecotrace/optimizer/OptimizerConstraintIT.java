package com.ecotrace.optimizer;

import com.ecotrace.auth.AuthController;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.optimizer.constraint.OptimizerConstraintDtos.OptimizerConstraintDto;
import com.ecotrace.optimizer.constraint.OptimizerConstraintDtos.UpdateOptimizerConstraintRequest;
import com.ecotrace.optimizer.constraint.OptimizerConstraintService;
import com.ecotrace.organization.dto.OrganizationDtos.UpsertFacilityRequest;
import com.ecotrace.organization.service.OrganizationService;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import com.ecotrace.support.TestTenant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** D2: lưu ràng buộc nhà máy, kiểm tra mục tiêu đủ hai phần, cách ly giữa doanh nghiệp. */
class OptimizerConstraintIT extends PostgresIntegrationTestSupport {

    @Autowired private AuthController auth;
    @Autowired private OrganizationService organizations;
    @Autowired private OptimizerConstraintService service;

    @AfterEach
    void logout() {
        TestTenant.logout();
    }

    private UUID newFacility(String company) {
        TestTenant.registerAndLogin(auth, company);
        return organizations.createFacility(new UpsertFacilityRequest("Nhà máy 1", null, "VN", "VN")).id();
    }

    @Test
    void emptyUntilDeclaredThenUpdatedInPlace() {
        UUID facility = newFacility("Thép Hòa An");
        assertThat(service.get(facility).budgetVnd()).isNull();

        service.update(facility, new UpdateOptimizerConstraintRequest(new BigDecimal("3000"),
                new BigDecimal("2000000000"), new BigDecimal("30"), 2030, null));
        OptimizerConstraintDto updated = service.update(facility, new UpdateOptimizerConstraintRequest(
                new BigDecimal("2500"), new BigDecimal("1500000000"), new BigDecimal("30"), 2030, "Mái nhà xưởng B"));

        OptimizerConstraintDto read = service.get(facility);
        assertThat(read.roofAreaM2()).isEqualByComparingTo("2500");
        assertThat(read.budgetVnd()).isEqualByComparingTo("1500000000");
        assertThat(read.targetYear()).isEqualTo(2030);
        assertThat(updated.note()).isEqualTo("Mái nhà xưởng B");
    }

    @Test
    void targetNeedsBothPercentageAndYear() {
        UUID facility = newFacility("Gỗ Minh Phát");
        assertThatThrownBy(() -> service.update(facility,
                new UpdateOptimizerConstraintRequest(null, null, new BigDecimal("30"), null, null)))
                .isInstanceOf(ApiException.class).hasMessageContaining("target year");
    }

    @Test
    void anotherOrganizationCannotReadOrWrite() {
        UUID facility = newFacility("May A");
        TestTenant.registerAndLogin(auth, "May B");
        assertThatThrownBy(() -> service.get(facility)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.update(facility,
                new UpdateOptimizerConstraintRequest(BigDecimal.ONE, null, null, null, null))).isInstanceOf(ApiException.class);
    }
}
