package com.ecotrace.calculation;

import com.ecotrace.activity.ActivityRepository;
import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.calculation.Scope2PreviewController.ApprovedElectricity;
import com.ecotrace.calculation.calculators.ElectricityCalculator;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.emissionfactor.EmissionFactorResolver;
import com.ecotrace.emissionfactor.domain.EmissionFactor;
import com.ecotrace.organization.domain.Facility;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.service.OrganizationService;
import com.ecotrace.validation.ElectricityRules;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class Scope2PreviewServiceTest {
    private final UUID organizationId = UUID.randomUUID();
    private final UUID facilityId = UUID.randomUUID();
    private final UUID periodId = UUID.randomUUID();
    private final LocalDate start = LocalDate.of(2026, 7, 1);
    private final LocalDate end = LocalDate.of(2026, 9, 30);
    private final OrganizationService organizations = mock(OrganizationService.class);
    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final EmissionFactorResolver factors = mock(EmissionFactorResolver.class);
    private final UnitConverter units = new UnitConverter();
    private final Scope2PreviewService service = new Scope2PreviewService(
            organizations, activities, factors, new ElectricityCalculator(units), units, new ElectricityRules());

    @BeforeEach
    void setUp() {
        var period = mock(ReportingPeriod.class);
        var facility = mock(Facility.class);
        when(organizations.requirePeriod(periodId)).thenReturn(period);
        when(period.getId()).thenReturn(periodId);
        when(period.getFacilityId()).thenReturn(facilityId);
        when(period.getOrganizationId()).thenReturn(organizationId);
        when(period.getStartDate()).thenReturn(start);
        when(period.getEndDate()).thenReturn(end);
        when(organizations.requireFacility(facilityId)).thenReturn(facility);
        when(facility.getCountry()).thenReturn("VN");
        when(facility.getGridRegion()).thenReturn("S2-SAMPLE");
    }

    @Test
    void calculatesApprovedMwhUsingBillingEndAndFacilityGrid() {
        LocalDate julyEnd = start.plusMonths(1).minusDays(1);
        useFactorAt(julyEnd);
        var preview = service.preview(periodId, new ApprovedElectricity(
                start, julyEnd, new BigDecimal("1.25"), "MWh", List.of(new BigDecimal("0.75"), new BigDecimal("0.50"))));
        assertThat(preview.co2eKg()).isEqualByComparingTo("824");
        assertThat(preview.electricityKwh()).isEqualByComparingTo("1250");
        assertThat(preview.factor().source()).isEqualTo("Synthetic Scope 2 fixture");
        assertThat(preview.factor().region()).isEqualTo("S2-SAMPLE");
        assertThat(preview.factor().version()).isEqualTo(1);
        assertThat(preview.warnings()).isEmpty();
    }

    @Test
    void warnsAboutMissingMonthsWithoutCountingMonthsAfterTheBill() {
        var date = LocalDate.of(2026, 8, 31);
        useFactorAt(date);
        var preview = service.preview(periodId, new ApprovedElectricity(date, date, BigDecimal.TEN, "kWh", null));
        assertThat(preview.warnings()).singleElement().satisfies(warning -> {
            assertThat(warning.code()).isEqualTo("ELECTRICITY_MONTHS_MISSING");
            assertThat(warning.months()).containsExactly("2026-07");
        });
    }

    @Test
    void flagsAnExistingMonthAndSpikeAfterNormalizingHistoricalAmounts() {
        useFactorAt(end);
        when(activities.findAllByOrganizationIdAndPeriodIdAndCategoryOrderByActivityDateDesc(
                organizationId, periodId, ActivityCategory.ELECTRICITY)).thenReturn(List.of(
                electric("1", "MWh", start), electric("1000", "kWh", start.plusMonths(1)),
                electric("15000", "kWh", end)));
        var preview = service.preview(periodId, new ApprovedElectricity(end, end, new BigDecimal("1600"), "kWh", null));
        assertThat(preview.warnings()).extracting(Scope2PreviewService.Warning::code)
                .containsExactly("ELECTRICITY_MONTH_ALREADY_RECORDED", "ELECTRICITY_CONSUMPTION_SPIKE");
    }

    @Test
    void rejectsTimeBandMismatchBeforeSelectingAFactor() {
        var request = new ApprovedElectricity(start, end, BigDecimal.TEN, "kWh", List.of(BigDecimal.ZERO));
        assertThatThrownBy(() -> service.preview(periodId, request)).isInstanceOfSatisfying(ApiException.class, error -> {
            assertThat(error.getCode()).isEqualTo("SCOPE2_INPUT_INVALID");
            assertThat(error.getDetails().toString()).contains("BAND_SUM_MISMATCH");
        });
        verifyNoInteractions(factors);
    }

    private void useFactorAt(LocalDate date) {
        when(factors.resolve(ActivityCategory.ELECTRICITY, "GRID", "S2-SAMPLE", date)).thenReturn(
                new EmissionFactor("S2_SCOPE2_SAMPLE", ActivityCategory.ELECTRICITY, "GRID", "S2-SAMPLE",
                        new BigDecimal("0.6592"), "kgCO2e", "kWh", "Synthetic Scope 2 fixture", 2026, start, end, 1));
    }

    private ActivityData electric(String quantity, String unit, LocalDate date) {
        return new ActivityData(organizationId, periodId, facilityId, ActivityData.EntryMethod.MANUAL,
                ActivityCategory.ELECTRICITY, "GRID", new BigDecimal(quantity), unit, date);
    }
}
