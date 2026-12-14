package com.ecotrace.optimizer.plan;

import com.ecotrace.activity.ActivityService;
import com.ecotrace.auth.AuthController;
import com.ecotrace.calculation.SummaryService;
import com.ecotrace.optimizer.constraint.OptimizerConstraintDtos.UpdateOptimizerConstraintRequest;
import com.ecotrace.optimizer.constraint.OptimizerConstraintService;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ChoiceResponse;
import com.ecotrace.optimizer.plan.PlannerDtos.Basis;
import com.ecotrace.optimizer.plan.PlannerDtos.Mode;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanRequest;
import com.ecotrace.optimizer.plan.PlannerDtos.Selection;
import com.ecotrace.optimizer.plan.PlannerDtos.SolverResponse;
import com.ecotrace.optimizer.plan.PlannerDtos.Status;
import com.ecotrace.organization.dto.OrganizationDtos.CreatePeriodRequest;
import com.ecotrace.organization.dto.OrganizationDtos.UpsertFacilityRequest;
import com.ecotrace.organization.service.OrganizationService;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import com.ecotrace.support.TestTenant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.ecotrace.optimizer.plan.PlanExplanationFixture.JSON;
import static com.ecotrace.optimizer.plan.PlanExplanationFixture.read;
import static com.ecotrace.optimizer.plan.PlanExplanationFixture.standard;
import static com.ecotrace.optimizer.plan.PlannerInputsTest.assertCode;
import static java.math.BigDecimal.TEN;
import static java.math.BigDecimal.ZERO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlanExplanationIT extends PostgresIntegrationTestSupport {
    @Autowired AuthController auth;
    @Autowired OrganizationService organizations;
    @Autowired ActivityService activities;
    @Autowired OptimizerConstraintService constraints;
    @Autowired SummaryService summaries;
    @Autowired PlanExplanationService service;
    @MockitoBean PlannerClient solver;
    @MockitoBean PlanExplanationClient client;

    @AfterEach
    void logout() {
        TestTenant.logout();
    }

    @Test
    void explainsARealLockedInventoryAgainstV15WithoutWritingToIt() throws Exception {
        TestTenant.registerAndLogin(auth, "D6 locked period");
        UUID facility = facility();
        UUID period = period(facility);
        activities.createManual(Map.of("periodId", period, "category", "ELECTRICITY", "subCategory", "GRID",
                "quantity", new BigDecimal("400000"), "unit", "kWh", "activityDate", "2026-12-31"));
        var saved = constraints.update(facility, new UpdateOptimizerConstraintRequest(
                new BigDecimal("60"), new BigDecimal("100000000"), TEN, 2030, "D6 fixture"));
        var inventory = summaries.getSummary(period);
        organizations.lockPeriod(period);
        assertThat(inventory.totalCo2eKg()).isEqualByComparingTo("247480");
        when(solver.solve(any())).thenReturn(new SolverResponse(Status.OPTIMAL, List.of(
                new Selection("LED_LIGHTING", 100), new Selection("SOLAR_ROOFTOP", 2), new Selection("VFD_MOTOR", 3))));
        when(client.choose(any())).thenReturn(Optional.of(JSON.readValue(read("choice-template.json"), ChoiceResponse.class)));

        var actual = service.explain(period, request(facility, Basis.INVENTORY, Mode.MAX_REDUCTION, new BigDecimal("100000000")));

        var expected = standard();
        assertThat(actual.plan()).usingRecursiveComparison()
                .ignoringFields("periodId", "facilityId")
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(expected.plan());
        assertThat(actual.plan().periodId()).isEqualTo(period);
        assertThat(actual.plan().facilityId()).isEqualTo(facility);
        assertThat(actual.explanation()).isEqualTo(expected.explanation());
        assertThat(organizations.requirePeriod(period).isLocked()).isTrue();
        assertThat(constraints.get(facility)).usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class).isEqualTo(saved);
        assertThat(summaries.getSummary(period)).isEqualTo(inventory);
        verify(solver).solve(any());
        verify(client).choose(any());
    }

    @Test
    void deniesCrossTenantOrMismatchedFacilityBeforeIssuingNetworkCalls() {
        TestTenant.registerAndLogin(auth, "D6 tenant A");
        UUID facility = facility();
        UUID period = period(facility);
        UUID mismatchedFacility = facility();
        assertCode(() -> service.explain(period, request(mismatchedFacility, Basis.EQUIPMENT_ONLY, Mode.MAX_REDUCTION, ZERO)),
                "NOT_FOUND");
        TestTenant.registerAndLogin(auth, "D6 tenant B");
        assertCode(() -> service.explain(period, request(facility, Basis.EQUIPMENT_ONLY, Mode.MAX_REDUCTION, ZERO)),
                "NOT_FOUND");
        verifyNoInteractions(solver, client);
    }

    @Test
    void missingInventoriesAndUnsuitableBasisFailBeforeIssuingNetworkCalls() {
        TestTenant.registerAndLogin(auth, "D6 missing inputs");
        UUID facility = facility();
        UUID period = period(facility);
        assertCode(() -> service.explain(period, request(facility, Basis.INVENTORY, Mode.MAX_REDUCTION, ZERO)),
                "BASELINE_UNAVAILABLE");
        assertCode(() -> service.explain(period, request(facility, Basis.EQUIPMENT_ONLY, Mode.MIN_COST, null)),
                "TARGET_REQUIRES_BASELINE");
        assertCode(() -> service.explain(period, request(facility, Basis.PROJECT_MONTHS, Mode.MAX_REDUCTION, ZERO)),
                "INVALID_PERIOD_BASIS");
        verifyNoInteractions(solver, client);
    }

    private UUID facility() {
        return organizations.createFacility(new UpsertFacilityRequest("Xưởng D6", null, "VN", "VN")).id();
    }

    private UUID period(UUID facility) {
        return organizations.createPeriod(new CreatePeriodRequest(facility, "Năm 2026",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))).id();
    }

    private static PlanRequest request(UUID facility, Basis basis, Mode mode, BigDecimal budget) {
        return new PlanRequest(facility, mode, budget, basis, new BigDecimal("60"), 100, 3, TEN, ZERO, null);
    }
}
