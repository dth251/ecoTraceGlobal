package com.ecotrace.reconciliation;

import com.ecotrace.activity.ActivityRepository;
import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.auth.AuthController;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.organization.domain.Industry;
import com.ecotrace.organization.dto.IndustryProfileDtos.UpdateIndustryProfileRequest;
import com.ecotrace.organization.dto.OrganizationDtos.CreatePeriodRequest;
import com.ecotrace.organization.dto.OrganizationDtos.UpsertFacilityRequest;
import com.ecotrace.organization.service.IndustryProfileService;
import com.ecotrace.organization.service.OrganizationService;
import com.ecotrace.product.ProductRepository;
import com.ecotrace.product.ProductionOutputRepository;
import com.ecotrace.product.domain.Product;
import com.ecotrace.product.domain.ProductionOutput;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import com.ecotrace.support.TestTenant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** B8: API kết quả đối chiếu chạy đủ 4 kiểm tra trên dữ liệu thật trong PostgreSQL. */
class ReconciliationApiIT extends PostgresIntegrationTestSupport {

    @Autowired private AuthController auth;
    @Autowired private IndustryProfileService profiles;
    @Autowired private OrganizationService organizations;
    @Autowired private ActivityRepository activities;
    @Autowired private ProductRepository products;
    @Autowired private ProductionOutputRepository outputs;
    @Autowired private ReconciliationController controller;

    @AfterEach
    void logout() {
        TestTenant.logout();
    }

    /** Xưởng may quý I/2026: 100 t sản phẩm, 118 t bông, 60.000 kWh mỗi tháng, một vận đơn khớp hóa đơn. */
    private record Setup(UUID orgId, UUID facilityId, UUID periodId) {
    }

    private Setup cleanTextileQuarter(String name) {
        UUID orgId = TestTenant.registerAndLogin(auth, name).organizationId();
        profiles.update(new UpdateIndustryProfileRequest(Industry.TEXTILE, List.of()));
        UUID facilityId = organizations.createFacility(new UpsertFacilityRequest("Xưởng 1", null, "VN", "VN")).id();
        UUID periodId = organizations.createPeriod(new CreatePeriodRequest(facilityId, "Q1-2026",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31))).id();
        Setup s = new Setup(orgId, facilityId, periodId);
        for (int m = 1; m <= 3; m++) {
            save(s, ActivityCategory.ELECTRICITY, "GRID", "120000", "kWh", LocalDate.of(2026, m, 28), Map.of());
        }
        save(s, ActivityCategory.PURCHASED_MATERIAL, "COTTON", "118000", "kg", LocalDate.of(2026, 2, 3), Map.of());
        save(s, ActivityCategory.UPSTREAM_TRANSPORT, "SEA", "59000", "tkm", LocalDate.of(2026, 2, 10),
                Map.of("form", Map.of("weightKg", "118000", "distanceKm", "500", "mode", "SEA")));
        Product shirt = products.save(new Product(orgId, "Áo thun", null, null, "t"));
        outputs.save(new ProductionOutput(periodId, shirt.getId(), new BigDecimal("100"), "t"));
        return s;
    }

    private void save(Setup s, ActivityCategory category, String sub, String qty, String unit, LocalDate date,
                      Map<String, Object> metadata) {
        activities.save(new ActivityData(s.orgId(), s.periodId(), s.facilityId(), ActivityData.EntryMethod.MANUAL,
                category, sub, new BigDecimal(qty), unit, date).withEvidence(null, null, metadata));
    }

    @Test
    void cleanDataPassesAllFourChecks() {
        Setup s = cleanTextileQuarter("May sạch số liệu");
        ReconciliationReport report = controller.report(s.periodId());
        assertThat(report.industry()).isEqualTo(Industry.TEXTILE);
        assertThat(report.checks()).extracting(CheckResult::code)
                .containsExactly("MASS_BALANCE", "ENERGY_INTENSITY", "SHIPMENT_MATCH", "PERIOD_CONTINUITY",
                        "ANOMALY_DETECTION");
        assertThat(report.checks()).filteredOn(c -> !c.code().equals("ANOMALY_DETECTION"))
                .allSatisfy(c -> assertThat(c.status()).isEqualTo(CheckStatus.PASSED));
        // M2: một quý dữ liệu chưa đủ lịch sử để so (cần 7 tháng), bỏ qua mà không gọi AI service
        assertThat(report.checks()).filteredOn(c -> c.code().equals("ANOMALY_DETECTION"))
                .singleElement().satisfies(c -> assertThat(c.status()).isEqualTo(CheckStatus.SKIPPED));
        assertThat(report.status()).isEqualTo(CheckStatus.PASSED);
        assertThat(report.checks().get(0).activityIds()).hasSize(1);
    }

    @Test
    void duplicatedBillAndExtraZeroAreCaught() {
        Setup s = cleanTextileQuarter("May có lỗi");
        // Nhập lại hóa đơn điện tháng 2 và gõ thừa số 0 ở hóa đơn tháng 3 bổ sung
        save(s, ActivityCategory.ELECTRICITY, "GRID", "120000", "kWh", LocalDate.of(2026, 2, 28), Map.of());
        save(s, ActivityCategory.ELECTRICITY, "GRID", "1200000", "kWh", LocalDate.of(2026, 3, 15), Map.of());
        ReconciliationReport report = controller.report(s.periodId());
        assertThat(report.status()).isEqualTo(CheckStatus.FAILED);
        assertThat(report.checks()).filteredOn(c -> c.code().equals("ENERGY_INTENSITY"))
                .singleElement().satisfies(c -> assertThat(c.status()).isEqualTo(CheckStatus.FAILED));
        assertThat(report.checks()).filteredOn(c -> c.code().equals("PERIOD_CONTINUITY"))
                .singleElement().satisfies(c -> assertThat(c.status()).isEqualTo(CheckStatus.FAILED));
    }

    @Test
    void anotherOrganizationCannotReadThePeriod() {
        Setup s = cleanTextileQuarter("May A");
        TestTenant.registerAndLogin(auth, "May B");
        assertThatThrownBy(() -> controller.report(s.periodId())).isInstanceOf(ApiException.class);
    }
}
