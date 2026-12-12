package com.ecotrace.calculation;

import com.ecotrace.activity.ActivityRepository;
import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.calculation.Scope2PreviewController.ApprovedElectricity;
import com.ecotrace.calculation.calculators.ElectricityCalculator;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.emissionfactor.EmissionFactorResolver;
import com.ecotrace.emissionfactor.domain.EmissionFactor;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.service.OrganizationService;
import com.ecotrace.reconciliation.check.PeriodContinuityCheck;
import com.ecotrace.validation.ElectricityRules;
import com.ecotrace.validation.ValidationIssue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class Scope2PreviewService {
    private static final BigDecimal SPIKE_MULTIPLIER = new BigDecimal("1.5");

    private final OrganizationService organizations;
    private final ActivityRepository activities;
    private final EmissionFactorResolver factors;
    private final ElectricityCalculator calculator;
    private final UnitConverter units;
    private final ElectricityRules rules;

    public Scope2PreviewService(OrganizationService organizations, ActivityRepository activities,
                                EmissionFactorResolver factors, ElectricityCalculator calculator,
                                UnitConverter units, ElectricityRules rules) {
        this.organizations = organizations;
        this.activities = activities;
        this.factors = factors;
        this.calculator = calculator;
        this.units = units;
        this.rules = rules;
    }

    public record Preview(UUID periodId, UUID facilityId, LocalDate startDate, LocalDate endDate,
                          short scope, String method, BigDecimal electricityKwh, BigDecimal co2eKg,
                          Factor factor, List<Warning> warnings) {
    }

    public record Warning(String field, String code, String message, List<String> months) {
    }

    public record Factor(String code, BigDecimal value, String unitNumerator, String unitDenominator,
                         String region, String source, int sourceYear, int version,
                         LocalDate validFrom, LocalDate validTo) {
        static Factor from(EmissionFactor factor) {
            return new Factor(factor.getCode(), factor.getValue(), factor.getUnitNumerator(),
                    factor.getUnitDenominator(), factor.getRegion(), factor.getSource(), factor.getSourceYear(),
                    factor.getVersion(), factor.getValidFrom(), factor.getValidTo());
        }
    }

    @Transactional(readOnly = true)
    public Preview preview(UUID periodId, ApprovedElectricity request) {
        var period = organizations.requirePeriod(periodId);
        var facility = organizations.requireFacility(period.getFacilityId());
        BigDecimal kwh = units.convert(request.quantity(), request.unit(), "kWh");
        List<BigDecimal> bands = request.bandQuantities() == null ? List.of()
                : request.bandQuantities().stream().map(amount -> units.convert(amount, request.unit(), "kWh")).toList();

        List<ValidationIssue> errors = new ArrayList<>();
        for (var issue : rules.validate(request.startDate(), request.endDate(), kwh, bands)) {
            String field = switch (issue.code()) {
                case "END_BEFORE_START" -> "endDate";
                case "NON_POSITIVE_KWH" -> "quantity";
                default -> "bandQuantities";
            };
            errors.add(ValidationIssue.error(field, issue.code(), issue.message()));
        }
        if (!bands.isEmpty() && bands.stream().allMatch(amount -> amount.signum() == 0)) {
            errors.add(ValidationIssue.error("bandQuantities", "BAND_SUM_MISMATCH",
                    "Sum of time bands does not match total_kwh"));
        }
        if (request.endDate().isBefore(period.getStartDate()) || request.endDate().isAfter(period.getEndDate())) {
            errors.add(ValidationIssue.error("endDate", "BILL_END_OUTSIDE_PERIOD",
                    "The billing end date must be within the reporting period"));
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SCOPE2_INPUT_INVALID",
                    "Review the approved electricity fields", errors);
        }

        String region = facility.getGridRegion() != null ? facility.getGridRegion() : facility.getCountry();
        EmissionFactor factor = factors.resolve(ActivityCategory.ELECTRICITY, "GRID", region, request.endDate());
        var emission = calculator.calculate(kwh, "kWh", factor);
        return new Preview(periodId, period.getFacilityId(), request.startDate(), request.endDate(),
                emission.scope(), emission.method(), kwh, emission.co2eKg(), Factor.from(factor),
                review(period, request, kwh));
    }

    private List<Warning> review(ReportingPeriod period, ApprovedElectricity request, BigDecimal kwh) {
        List<Warning> warnings = new ArrayList<>();
        if (request.startDate().isBefore(period.getStartDate())) {
            warnings.add(new Warning("startDate", "BILL_START_BEFORE_PERIOD",
                    "The invoice starts before the reporting period. The full amount is attributed to its end date.", List.of()));
        }
        var month = YearMonth.from(request.endDate());
        var monthly = new TreeMap<YearMonth, BigDecimal>(Comparator.reverseOrder());
        for (var activity : activities.findAllByOrganizationIdAndPeriodIdAndCategoryOrderByActivityDateDesc(
                period.getOrganizationId(), period.getId(), ActivityCategory.ELECTRICITY)) {
            if (units.isSupported(activity.getUnit()) && units.dimensionOf(activity.getUnit()) == UnitConverter.Dimension.ENERGY) {
                monthly.merge(YearMonth.from(activity.getActivityDate()),
                        units.convert(activity.getQuantity(), activity.getUnit(), "kWh"), BigDecimal::add);
            }
        }
        if (monthly.containsKey(month)) {
            warnings.add(new Warning("endDate", "ELECTRICITY_MONTH_ALREADY_RECORDED",
                    "This reporting period already has an electricity entry for " + month, List.of(month.toString())));
        }
        var previous = monthly.entrySet().stream().filter(entry -> entry.getKey().isBefore(month))
                .map(Map.Entry::getValue).filter(total -> total.signum() > 0).limit(3).toList();
        if (previous.size() >= 2) {
            BigDecimal total = previous.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            if (kwh.multiply(BigDecimal.valueOf(previous.size())).compareTo(total.multiply(SPIKE_MULTIPLIER)) > 0) {
                warnings.add(new Warning("quantity", "ELECTRICITY_CONSUMPTION_SPIKE",
                        "Consumption is more than 1.5 times the mean of the recent recorded months", List.of()));
            }
        }
        monthly.putIfAbsent(month, kwh);
        List<String> missing = PeriodContinuityCheck.missingElectricityMonths(
                YearMonth.from(period.getStartDate()), month, monthly.keySet());
        if (!missing.isEmpty()) {
            warnings.add(new Warning("endDate", "ELECTRICITY_MONTHS_MISSING",
                    "Months without an electricity entry: " + String.join(", ", missing), missing));
        }
        return warnings;
    }
}
