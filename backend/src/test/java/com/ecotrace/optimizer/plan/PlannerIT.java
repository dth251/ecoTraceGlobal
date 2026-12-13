package com.ecotrace.optimizer.plan;

import com.ecotrace.activity.ActivityRepository;
import com.ecotrace.activity.ActivityService;
import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.auth.AuthController;
import com.ecotrace.calculation.SummaryService;
import com.ecotrace.optimizer.constraint.OptimizerConstraintDtos.UpdateOptimizerConstraintRequest;
import com.ecotrace.optimizer.constraint.OptimizerConstraintService;
import com.ecotrace.optimizer.option.AbatementOptionController;
import com.ecotrace.optimizer.option.AbatementOptionDto;
import com.ecotrace.optimizer.plan.PlannerDtos.Basis;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccBar;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccStatus;
import com.ecotrace.optimizer.plan.PlannerDtos.Mode;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanRequest;
import com.ecotrace.optimizer.plan.PlannerDtos.Selection;
import com.ecotrace.optimizer.plan.PlannerDtos.SolverResponse;
import com.ecotrace.optimizer.plan.PlannerDtos.Status;
import com.ecotrace.optimizer.plan.PlannerDtos.Warning;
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
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.ecotrace.optimizer.plan.PlannerInputsTest.assertCode;
import static java.math.BigDecimal.TEN;
import static java.math.BigDecimal.ZERO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlannerIT extends PostgresIntegrationTestSupport {
    @Autowired AuthController auth;
    @Autowired OrganizationService organizations;
    @Autowired ActivityService activities;
    @Autowired ActivityRepository activityRepository;
    @Autowired OptimizerConstraintService constraints;
    @Autowired SummaryService summaries;
    @Autowired PlannerService planner;
    @Autowired AbatementOptionController catalog;
    @MockitoBean PlannerClient solver;

    @AfterEach
    void logout() {
        TestTenant.logout();
    }

    @Test
    void readsV15AndMakesNoChangesToPeriodOrSavedConstraints() {
        TestTenant.registerAndLogin(auth, "D3 locked test");
        UUID facility = facility();
        UUID period = period(facility, "2026-01-01", "2026-12-31");
        electricity(period, "400000", "2026-12-31");
        var saved = constraints.update(facility, new UpdateOptimizerConstraintRequest(
                new BigDecimal("60"), new BigDecimal("100000000"), TEN, 2030, "Fixture"));
        var baseline = summaries.getSummary(period);
        assertThat(baseline.totalCo2eKg()).isEqualByComparingTo("247480");
        organizations.lockPeriod(period);
        when(solver.solve(any())).thenReturn(
                new SolverResponse(Status.OPTIMAL, List.of(new Selection("LED_LIGHTING", 1))));
        var result = planner.plan(period, request(facility, Basis.INVENTORY));
        assertThat(result.items().getFirst().annualReductionKg()).isEqualByComparingTo("66.8196");
        assertThat(result.items().getFirst().annualSavingVnd()).isEqualByComparingTo("197964");
        assertThat(result.warnings()).contains(new Warning("ABOVE_SAVED_BUDGET", null));
        assertThat(result.targetKg()).isEqualByComparingTo("24748");
        assertThat(result.targetYear()).isEqualTo(2030);
        planner.plan(period, request(facility, Basis.INVENTORY));
        assertThat(organizations.requirePeriod(period).isLocked()).isTrue();
        assertThat(constraints.get(facility)).usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class).isEqualTo(saved);
        assertThat(summaries.getSummary(period)).isEqualTo(baseline);
    }

    @Test
    void rejectsWrongFacilityAndCrossTenantCallsWithoutCallingSolver() {
        TestTenant.registerAndLogin(auth, "D3 tenant A");
        UUID facility = facility();
        UUID period = period(facility, "2026-01-01", "2026-12-31");
        UUID otherFacility = facility();
        assertCode(() -> planner.plan(period, request(otherFacility, Basis.EQUIPMENT_ONLY)), "NOT_FOUND");
        TestTenant.registerAndLogin(auth, "D3 tenant B");
        assertCode(() -> planner.plan(period, request(facility, Basis.EQUIPMENT_ONLY)), "NOT_FOUND");
        verifyNoInteractions(solver);
    }

    @Test
    void returnsV15MaccForAPlanFromALockedPeriod() {
        TestTenant.registerAndLogin(auth, "D4 locked period");
        UUID facility = facility();
        UUID period = period(facility, "2026-01-01", "2026-12-31");
        electricity(period, "400000", "2026-12-31");
        var saved = constraints.update(facility, new UpdateOptimizerConstraintRequest(
                new BigDecimal("60"), new BigDecimal("100000000"), TEN, 2030, "Fixture"));
        var baseline = summaries.getSummary(period);
        organizations.lockPeriod(period);
        when(solver.solve(any())).thenReturn(new SolverResponse(Status.OPTIMAL, List.of(
                new Selection("LED_LIGHTING", 100), new Selection("SOLAR_ROOFTOP", 2), new Selection("VFD_MOTOR", 3))));

        var result = planner.plan(period, new PlanRequest(facility, Mode.MAX_REDUCTION, new BigDecimal("100000000"),
                Basis.INVENTORY, new BigDecimal("60"), 100, 3, TEN, ZERO, null));
        assertThat(result.targetMet()).isFalse();
        assertThat(result.totals().annualReductionKg()).isEqualByComparingTo("23139.38");
        assertThat(result.macc().status()).isEqualTo(MaccStatus.READY);
        assertThat(result.macc().totalReductionTonnes()).isEqualByComparingTo("23.13938");
        var items = result.macc().bars();
        assertThat(items).extracting(MaccBar::code).containsExactly("VFD_MOTOR", "LED_LIGHTING", "SOLAR_ROOFTOP");
        var options = catalog.list().stream().collect(Collectors.toMap(AbatementOptionDto::code, Function.identity()));
        assertCatalogMetrics(items.get(0), options.get("VFD_MOTOR"), 10, "-2619202", "1.16");
        assertCatalogMetrics(items.get(1), options.get("LED_LIGHTING"), 10, "-2513694", "1.52");
        assertCatalogMetrics(items.get(2), options.get("SOLAR_ROOFTOP"), 25, "-2490209", "3.99");

        assertThat(organizations.requirePeriod(period).isLocked()).isTrue();
        assertThat(constraints.get(facility)).usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class).isEqualTo(saved);
        assertThat(summaries.getSummary(period)).isEqualTo(baseline);
    }

    @Test
    void usesFractionalBoilerCapacityAndLifetimeFromTheCatalog() {
        TestTenant.registerAndLogin(auth, "D4 boiler");
        UUID facility = facility();
        UUID period = period(facility, "2026-01-01", "2026-12-31");
        when(solver.solve(any())).thenReturn(new SolverResponse(Status.OPTIMAL, List.of(new Selection("BIOMASS_BOILER", 1))));
        var result = planner.plan(period, new PlanRequest(facility, Mode.MAX_REDUCTION, new BigDecimal("1000000000"),
                Basis.EQUIPMENT_ONLY, ZERO, 0, 0, ZERO, new BigDecimal("0.5"), null));
        assertThat(result.macc().totalReductionTonnes()).isEqualByComparingTo("402");
        assertThat(result.macc().bars()).singleElement().satisfies(bar -> {
            var boiler = catalog.list().stream().filter(o -> "BIOMASS_BOILER".equals(o.code())).findFirst().orElseThrow();
            assertCatalogMetrics(bar, boiler, 15, "-2819237", "0.83");
        });
    }

    private static void assertCatalogMetrics(MaccBar bar, AbatementOptionDto option, int life, String cost, String payback) {
        assertThat(bar.code()).isEqualTo(option.code());
        assertThat(bar.lifetimeYears()).isEqualTo(option.lifetimeYears()).isEqualTo(life);
        assertThat(bar.costPerTonneCo2eVnd()).isEqualByComparingTo(option.costPerTonneCo2eVnd())
                .isEqualByComparingTo(cost);
        assertThat(bar.simplePaybackYears()).isEqualByComparingTo(option.simplePaybackYears())
                .isEqualByComparingTo(payback);
    }

    @Test
    void rejectsEmptyAndPartiallyCalculatedPeriods() {
        var principal = TestTenant.registerAndLogin(auth, "D3 incomplete inventory");
        UUID facility = facility();
        UUID period = period(facility, "2026-01-01", "2026-12-31");
        assertCode(() -> planner.plan(period, request(facility, Basis.INVENTORY)), "BASELINE_UNAVAILABLE");
        electricity(period, "1000", "2026-12-31");
        activityRepository.save(new ActivityData(principal.organizationId(), period, facility, ActivityData.EntryMethod.MANUAL,
                ActivityCategory.ELECTRICITY, "GRID", BigDecimal.ONE, "kWh", LocalDate.parse("2026-12-30")));
        assertCode(() -> planner.plan(period, request(facility, Basis.INVENTORY)), "BASELINE_UNAVAILABLE");
        verifyNoInteractions(solver);
    }

    @Test
    void handlesLeapMonthQuarterAndTwelveMonthsAcrossYears() {
        TestTenant.registerAndLogin(auth, "D3 prorating");
        UUID facility = facility();
        UUID leapMonth = period(facility, "2024-02-01", "2024-02-29");
        electricity(leapMonth, "10000", "2024-02-19");
        var monthly = summaries.getSummary(leapMonth).totalCo2eKg();
        assertCode(() -> planner.plan(leapMonth, request(facility, Basis.INVENTORY)), "INVALID_PERIOD_BASIS");
        when(solver.solve(any())).thenReturn(new SolverResponse(Status.OPTIMAL, List.of()));
        var projected = planner.plan(leapMonth, request(facility, Basis.PROJECT_MONTHS));
        assertThat(projected.projectedFromMonths()).isEqualTo(1);
        assertThat(projected.baselineKg()).isEqualByComparingTo(monthly.multiply(new BigDecimal("12")));

        UUID quarter = period(facility, "2025-10-01", "2025-12-31");
        electricity(quarter, "16000", "2025-12-19");
        var quarterly = summaries.getSummary(quarter).totalCo2eKg();
        var fromQuarter = planner.plan(quarter, request(facility, Basis.PROJECT_MONTHS));
        assertThat(fromQuarter.projectedFromMonths()).isEqualTo(3);
        assertThat(fromQuarter.baselineKg()).isEqualByComparingTo(quarterly.multiply(new BigDecimal("4")));

        UUID crossYear = period(facility, "2025-07-01", "2026-06-30");
        electricity(crossYear, "400000", "2026-06-30");
        var crossYearResult = planner.plan(crossYear, request(facility, Basis.INVENTORY));
        assertThat(crossYearResult.baselineKg()).isEqualByComparingTo("247480");
        assertThat(crossYearResult.projectedFromMonths()).isNull();
    }

    private UUID facility() {
        return organizations.createFacility(new UpsertFacilityRequest("Xưởng D3", null, "VN", "VN")).id();
    }

    private UUID period(UUID facility, String start, String end) {
        return organizations.createPeriod(new CreatePeriodRequest(facility, "D3 " + start,
                LocalDate.parse(start), LocalDate.parse(end))).id();
    }

    private void electricity(UUID period, String qty, String date) {
        activities.createManual(Map.of("periodId", period, "category", "ELECTRICITY", "subCategory", "GRID",
                "quantity", new BigDecimal(qty), "unit", "kWh", "activityDate", date));
    }

    private static PlanRequest request(UUID facility, Basis basis) {
        return new PlanRequest(facility, Mode.MAX_REDUCTION, new BigDecimal("150000000"), basis,
                new BigDecimal("60"), 100, 3, TEN, ZERO, null);
    }
}
