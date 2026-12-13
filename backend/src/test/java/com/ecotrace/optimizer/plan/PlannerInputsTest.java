package com.ecotrace.optimizer.plan;

import com.ecotrace.activity.ActivityRepository;
import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.calculation.EmissionRecordRepository;
import com.ecotrace.calculation.SummaryService;
import com.ecotrace.calculation.SummaryService.PeriodSummary;
import com.ecotrace.calculation.SummaryService.SourceItem;
import com.ecotrace.calculation.domain.EmissionRecord;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.optimizer.constraint.OptimizerConstraintDtos.OptimizerConstraintDto;
import com.ecotrace.optimizer.constraint.OptimizerConstraintService;
import com.ecotrace.optimizer.option.AbatementOption;
import com.ecotrace.optimizer.option.AbatementOptionRepository;
import com.ecotrace.optimizer.plan.PlannerDtos.Basis;
import com.ecotrace.optimizer.plan.PlannerDtos.Mode;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanRequest;
import com.ecotrace.optimizer.plan.PlannerDtos.Pool;
import com.ecotrace.optimizer.plan.PlannerDtos.SolverOption;
import com.ecotrace.optimizer.plan.PlannerDtos.Warning;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.service.OrganizationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.math.BigDecimal.ZERO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlannerInputsTest {
    static final UUID PERIOD = UUID.randomUUID();
    static final UUID FACILITY = UUID.randomUUID();
    private static final UUID ORGANIZATION = UUID.randomUUID();
    private static final UUID ACTIVITY = UUID.randomUUID();

    final OrganizationService organizations = mock(OrganizationService.class);
    final OptimizerConstraintService constraints = mock(OptimizerConstraintService.class);
    final AbatementOptionRepository catalog = mock(AbatementOptionRepository.class);
    final SummaryService summaries = mock(SummaryService.class);
    final ActivityRepository activities = mock(ActivityRepository.class);
    final EmissionRecordRepository emissions = mock(EmissionRecordRepository.class);
    final PlannerInputs inputs = new PlannerInputs(organizations, constraints, catalog, summaries, activities, emissions);

    @BeforeEach
    void setup() {
        period("2026-01-01", "2026-12-31");
        saved(null);
        var entries = List.of(boiler(), led(null), solar(), mill(null));
        when(catalog.findAllByOrderByCodeAsc()).thenReturn(entries);
    }

    @Test
    void multipliesV15RatesByWholeMotorAndBoilerSizes() {
        var result = inputs.load(PERIOD, request("100000000", Basis.EQUIPMENT_ONLY, "60", 3, "5.5", "0.5"));
        assertThat(result.solverRequest().options()).containsExactly(
                new SolverOption("BIOMASS_BOILER", Pool.DIESEL, 1, 1_000_000_000_000L, 402_000_000_000L),
                new SolverOption("LED_LIGHTING", Pool.GRID, 100, 300_000_000L, 66_819_600L),
                new SolverOption("SOLAR_ROOFTOP", Pool.GRID, 10, 9_500_000_000L, 804_310_000L),
                new SolverOption("VFD_MOTOR", Pool.GRID, 3, 9_350_000_000L, 2_722_280_000L));
        assertThat(result.solverRequest().capsMicroKg()).isNull();
        assertThat(result.warnings()).containsExactly(new Warning("EQUIPMENT_ONLY", null));
        verifyNoInteractions(activities, emissions, summaries);
    }

    @Test
    void honorsZeroAndFractionalMaxUnitsAndSmallerSavedRoof() {
        saved("23.99");
        var entries = List.of(led("0"), mill("12.13"), solar());
        when(catalog.findAllByOrderByCodeAsc()).thenReturn(entries);
        var result = inputs.load(PERIOD, request("1", Basis.EQUIPMENT_ONLY, "60", 4, "5.5", "0"));
        assertThat(result.solverRequest().options()).extracting(SolverOption::limit).containsExactly(3, 2);
        assertThat(result.roofAreaM2()).isEqualByComparingTo("23.99");
        assertThat(result.warnings()).contains(new Warning("ROOF_CAPPED", null));
    }

    @Test
    void missingRoofDisablesSolarAndZeroBudgetIsSent() {
        var entries = List.of(solar(), led(null));
        when(catalog.findAllByOrderByCodeAsc()).thenReturn(entries);
        var result = inputs.load(PERIOD, request("0", Basis.EQUIPMENT_ONLY, null, 0, "0", "0"));
        assertThat(result.solverRequest().options()).extracting(SolverOption::code).containsExactly("LED_LIGHTING");
        assertThat(result.solverRequest().budgetMilliVnd()).isZero();
        assertThat(result.warnings()).contains(new Warning("ROOF_UNKNOWN", null));
    }

    @Test
    void excludesOtherElectricityAndFuelsFromSourceCaps() {
        login();
        try {
            baseline("106.25", source("ELECTRICITY", null, "4.00"), source("ELECTRICITY", "GRID", "8.00"),
                    source("ELECTRICITY", "SOLAR", "10"), source("STATIONARY_FUEL", "DIESEL", "0.25"),
                    source("STATIONARY_FUEL", "GASOLINE", "20"), source("MOBILE_FUEL", "DIESEL", "30"),
                    source("PURCHASED_STEAM", "OIL_BOILER", "34"));
            var result = inputs.load(PERIOD, request("100000000", Basis.INVENTORY, "60", 3, "10", "1"));
            assertThat(result.solverRequest().capsMicroKg()).isEqualTo(Map.of(Pool.GRID, 12_000_000L, Pool.DIESEL, 250_000L));
            assertThat(result.baselineKg()).isEqualByComparingTo("106.25");
        } finally {
            com.ecotrace.support.TestTenant.logout();
        }
    }

    @Test
    void proratesAfterSummingAndCeilsTargetAtMicroKgBoundary() {
        login();
        try {
            period("2026-01-01", "2026-07-31");
            baseline("1", source("ELECTRICITY", "GRID", "1"));
            var request = new PlanRequest(FACILITY, Mode.MIN_COST, null, Basis.PROJECT_MONTHS,
                    null, 1, 0, ZERO, ZERO, new BigDecimal("33.33"));
            var result = inputs.load(PERIOD, request);
            assertThat(result.projectedFromMonths()).isEqualTo(7);
            assertThat(result.solverRequest().capsMicroKg().get(Pool.GRID)).isEqualTo(1_714_285L);
            assertThat(result.target().microKg()).isEqualTo(571_372L);
            assertThat(result.solverRequest().budgetMilliVnd()).isNull();
        } finally {
            com.ecotrace.support.TestTenant.logout();
        }
    }

    @Test
    void rejectsIncompleteOrInconsistentInventory() {
        login();
        try {
            baseline("3", source("ELECTRICITY", "GRID", "2"));
            var request = request("100000000", Basis.INVENTORY, "60", 0, "0", "0");
            assertCode(() -> inputs.load(PERIOD, request), "BASELINE_UNAVAILABLE");
            when(emissions.findAllByActivityDataIdIn(any())).thenReturn(List.of());
            assertCode(() -> inputs.load(PERIOD, request), "BASELINE_UNAVAILABLE");
        } finally {
            com.ecotrace.support.TestTenant.logout();
        }
    }

    @Test
    void rejectsInvalidCatalogAndOversizedSolverTotalsButAllowsZeroPrice() {
        var request = request("0", Basis.EQUIPMENT_ONLY, null, 0, "0", "0");
        var freeLed = led(null);
        when(freeLed.getCapexPerUnitVnd()).thenReturn(ZERO);
        when(catalog.findAllByOrderByCodeAsc()).thenReturn(List.of(freeLed));
        assertThat(inputs.load(PERIOD, request).solverRequest().options().getFirst().costMilliVnd()).isZero();

        when(freeLed.getCapexPerUnitVnd()).thenReturn(new BigDecimal("100000000000001"));
        assertCode(() -> inputs.load(PERIOD, request), "PLANNER_RANGE");
        when(freeLed.getUnit()).thenReturn("kWp");
        assertCode(() -> inputs.load(PERIOD, request), "INVALID_CATALOG");
        when(catalog.findAllByOrderByCodeAsc()).thenReturn(List.of());
        assertCode(() -> inputs.load(PERIOD, request), "EMPTY_CATALOG");
    }

    @Test
    void skipsZeroReductionAndRejectsInvalidRatesBeforeComputingOptionMetrics() {
        var request = request("100000000", Basis.EQUIPMENT_ONLY, "0", 0, "0", "0");
        var option = led(null);
        when(catalog.findAllByOrderByCodeAsc()).thenReturn(List.of(option));
        when(option.getAnnualCo2eReductionKgPerUnit()).thenReturn(ZERO);

        var snapshot = inputs.load(PERIOD, request);
        assertThat(snapshot.solverRequest().options()).isEmpty();
        assertThat(snapshot.warnings()).contains(new Warning("ZERO_REDUCTION", "LED_LIGHTING"));

        when(option.getAnnualCo2eReductionKgPerUnit()).thenReturn(BigDecimal.ONE.negate());
        assertCode(() -> inputs.load(PERIOD, request), "INVALID_CATALOG");
        when(option.getAnnualCo2eReductionKgPerUnit()).thenReturn(BigDecimal.ONE);
        when(option.getLifetimeYears()).thenReturn(0);
        assertCode(() -> inputs.load(PERIOD, request), "INVALID_CATALOG");
        when(option.getLifetimeYears()).thenReturn(10);
        when(option.getCapexPerUnitVnd()).thenReturn(BigDecimal.ONE.negate());
        assertCode(() -> inputs.load(PERIOD, request), "INVALID_CATALOG");
    }

    static PlanRequest request(String budget, Basis basis, String roof, int motors, String kw, String boiler) {
        return new PlanRequest(FACILITY, Mode.MAX_REDUCTION, decimal(budget), basis, decimal(roof),
                100, motors, decimal(kw), decimal(boiler), null);
    }

    private static BigDecimal decimal(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private void period(String start, String end) {
        when(organizations.requirePeriod(PERIOD)).thenReturn(new ReportingPeriod(ORGANIZATION, FACILITY,
                "D3", LocalDate.parse(start), LocalDate.parse(end)));
    }

    private void saved(String roof) {
        when(constraints.get(FACILITY)).thenReturn(new OptimizerConstraintDto(FACILITY, decimal(roof), null, null, null, null));
    }

    private static void login() {
        var principal = new com.ecotrace.auth.AuthPrincipal(UUID.randomUUID(), ORGANIZATION, "test@example.com",
                com.ecotrace.organization.domain.Role.OWNER);
        var auth = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal, null);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private void baseline(String total, SourceItem... sources) {
        var activity = mock(ActivityData.class);
        when(activity.getId()).thenReturn(ACTIVITY);
        when(activities.findAllByOrganizationIdAndPeriodIdOrderByActivityDateDesc(ORGANIZATION, PERIOD))
                .thenReturn(List.of(activity));
        var record = new EmissionRecord(ACTIVITY, UUID.randomUUID(), (short) 2, null, decimal(total), "D3", "test");
        when(emissions.findAllByActivityDataIdIn(any())).thenReturn(List.of(record));
        when(summaries.getSummary(PERIOD)).thenReturn(
                new PeriodSummary(PERIOD, decimal(total), ZERO, ZERO, ZERO, List.of(), Arrays.asList(sources)));
    }

    private static SourceItem source(String category, String subcategory, String kg) {
        return new SourceItem(category, subcategory, (short) 2, decimal(kg));
    }

    static AbatementOption solar() {
        var option = option("SOLAR_ROOFTOP", "kWp", ActivityCategory.ELECTRICITY, "9500000", "2382900", "804.31", null);
        when(option.getConstraintType()).thenReturn(AbatementOption.ConstraintType.ROOF_AREA_M2);
        when(option.getConstraintPerUnit()).thenReturn(new BigDecimal("6"));
        return option;
    }

    static AbatementOption led(String max) {
        return option("LED_LIGHTING", "bộ đèn", ActivityCategory.ELECTRICITY, "300000", "197964", "66.8196", max);
    }

    static AbatementOption mill(String max) {
        return option("VFD_MOTOR", "kW động cơ", ActivityCategory.ELECTRICITY, "1700000", "1466400", "494.96", max);
    }

    static AbatementOption boiler() {
        return option("BIOMASS_BOILER", "t/h hơi", ActivityCategory.STATIONARY_FUEL,
                "2000000000", "2400000000", "804000", null);
    }

    private static AbatementOption option(String code, String unit, ActivityCategory category,
                                          String price, String savings, String reduction, String max) {
        var option = mock(AbatementOption.class);
        when(option.getCode()).thenReturn(code);
        when(option.getNameVi()).thenReturn("Giải pháp " + code);
        when(option.getNameEn()).thenReturn("Solution " + code);
        when(option.getUnit()).thenReturn(unit);
        when(option.getAffectedCategory()).thenReturn(category);
        when(option.getCapexPerUnitVnd()).thenReturn(decimal(price));
        when(option.getAnnualSavingPerUnitVnd()).thenReturn(decimal(savings));
        when(option.getAnnualCo2eReductionKgPerUnit()).thenReturn(decimal(reduction));
        when(option.getLifetimeYears()).thenReturn(10);
        when(option.getMaxUnits()).thenReturn(decimal(max));
        when(option.getAssumptions()).thenReturn("Test assumption");
        when(option.getSource()).thenReturn("Test source");
        when(option.isAssumption()).thenReturn(true);
        return option;
    }

    static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getCode()).isEqualTo(code));
    }
}
