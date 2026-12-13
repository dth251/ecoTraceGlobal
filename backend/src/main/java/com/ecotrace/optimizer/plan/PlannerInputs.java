package com.ecotrace.optimizer.plan;

import com.ecotrace.activity.ActivityRepository;
import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.calculation.EmissionRecordRepository;
import com.ecotrace.calculation.SummaryService;
import com.ecotrace.calculation.SummaryService.SourceItem;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.common.tenant.TenantContext;
import com.ecotrace.optimizer.constraint.OptimizerConstraintService;
import com.ecotrace.optimizer.option.AbatementOption;
import com.ecotrace.optimizer.option.AbatementOptionDto;
import com.ecotrace.optimizer.option.AbatementOptionRepository;
import com.ecotrace.optimizer.plan.PlannerDtos.Basis;
import com.ecotrace.optimizer.plan.PlannerDtos.Mode;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanRequest;
import com.ecotrace.optimizer.plan.PlannerDtos.Pool;
import com.ecotrace.optimizer.plan.PlannerDtos.SolverOption;
import com.ecotrace.optimizer.plan.PlannerDtos.SolverRequest;
import com.ecotrace.optimizer.plan.PlannerDtos.Warning;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.service.OrganizationService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static java.math.BigDecimal.ONE;
import static java.math.BigDecimal.ZERO;

@Component
public class PlannerInputs {
    private static final BigInteger SOLVER_BOUND = BigInteger.TEN.pow(18);
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    private final OrganizationService organizations;
    private final OptimizerConstraintService constraints;
    private final AbatementOptionRepository catalog;
    private final SummaryService summaries;
    private final ActivityRepository activities;
    private final EmissionRecordRepository emissions;

    public PlannerInputs(OrganizationService organizations, OptimizerConstraintService constraints,
                         AbatementOptionRepository catalog, SummaryService summaries,
                         ActivityRepository activities, EmissionRecordRepository emissions) {
        this.organizations = organizations;
        this.constraints = constraints;
        this.catalog = catalog;
        this.summaries = summaries;
        this.activities = activities;
        this.emissions = emissions;
    }

    record Candidate(AbatementOptionDto option, BigDecimal unitsPerLot, SolverOption solverOption) {}
    record Target(BigDecimal pct, long microKg, Integer year) {}
    record Snapshot(BigDecimal roofAreaM2, BigDecimal baselineKg, Integer projectedFromMonths,
                    Target target, List<Warning> warnings, List<Candidate> candidates, SolverRequest solverRequest) {}

    private enum OptionKind {
        BIOMASS_BOILER("t/h hơi", ActivityCategory.STATIONARY_FUEL, Pool.DIESEL),
        LED_LIGHTING("bộ đèn", ActivityCategory.ELECTRICITY, Pool.GRID),
        SOLAR_ROOFTOP("kWp", ActivityCategory.ELECTRICITY, Pool.GRID),
        VFD_MOTOR("kW động cơ", ActivityCategory.ELECTRICITY, Pool.GRID);

        private final String unit;
        private final ActivityCategory category;
        private final Pool pool;

        OptionKind(String unit, ActivityCategory category, Pool pool) {
            this.unit = unit;
            this.category = category;
            this.pool = pool;
        }

        static OptionKind find(String code) {
            return Arrays.stream(values()).filter(kind -> kind.name().equals(code)).findFirst().orElse(null);
        }
    }

    private record Baseline(BigDecimal recordedKg, int months, Map<Pool, Long> caps) {
        BigDecimal annualKg() {
            return recordedKg.multiply(TWELVE).divide(BigDecimal.valueOf(months), MathContext.DECIMAL128);
        }

        long requiredMicroKg(BigDecimal pct) {
            return solverAmount(recordedKg.multiply(TWELVE).multiply(pct).movePointRight(4)
                    .divide(BigDecimal.valueOf(months), 0, RoundingMode.CEILING));
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot load(UUID periodId, PlanRequest request) {
        ReportingPeriod period = organizations.requirePeriod(periodId);
        if (!period.getFacilityId().equals(request.facilityId())) {
            throw ApiException.notFound("reporting_period", periodId);
        }
        var saved = constraints.get(request.facilityId());
        var warnings = new ArrayList<Warning>();
        BigDecimal roof = effectiveRoof(request.roofAreaM2(), saved.roofAreaM2(), warnings);
        if (request.budgetVnd() != null && saved.budgetVnd() != null
                && request.budgetVnd().compareTo(saved.budgetVnd()) > 0) {
            warnings.add(new Warning("ABOVE_SAVED_BUDGET", null));
        }

        boolean minimumCost = request.mode() == Mode.MIN_COST;
        Integer projectedMonths = null;
        Baseline baseline = null;
        if (request.basis() == Basis.EQUIPMENT_ONLY) {
            if (minimumCost) throw unprocessable("TARGET_REQUIRES_BASELINE", "A target requires an inventory baseline");
            warnings.add(new Warning("EQUIPMENT_ONLY", null));
        } else {
            int months = monthsInPeriod(period, request.basis());
            baseline = baseline(periodId, months);
            if (request.basis() == Basis.PROJECT_MONTHS) {
                projectedMonths = months;
                warnings.add(new Warning("PROJECTED_BASELINE", null));
            }
        }

        BigDecimal targetPct = request.targetReductionPct();
        Integer targetYear = null;
        if (targetPct == null && (minimumCost || baseline != null && saved.targetYear() != null)) {
            targetPct = saved.targetReductionPct();
            targetYear = saved.targetYear();
        }
        if (minimumCost && targetPct == null) {
            throw unprocessable("TARGET_REQUIRED", "A reduction target is required");
        }
        Target target = targetPct == null ? null : new Target(targetPct, baseline.requiredMicroKg(targetPct), targetYear);
        var candidates = candidates(request, roof, warnings);
        var options = candidates.stream().map(Candidate::solverOption).toList();
        checkTotalsInRange(options);
        var solverRequest = new SolverRequest(request.mode(),
                request.budgetVnd() == null ? null : solverAmount(request.budgetVnd().movePointRight(3)),
                baseline == null ? null : baseline.caps(), minimumCost ? target.microKg() : null, options);

        return new Snapshot(roof, baseline == null ? null : baseline.annualKg(), projectedMonths, target,
                List.copyOf(warnings), candidates, solverRequest);
    }

    private static BigDecimal effectiveRoof(BigDecimal entered, BigDecimal saved, List<Warning> warnings) {
        if (entered == null) return saved;
        if (saved == null || entered.compareTo(saved) <= 0) return entered;
        warnings.add(new Warning("ROOF_CAPPED", null));
        return saved;
    }

    static int monthsInPeriod(ReportingPeriod period, Basis basis) {
        LocalDate start = period.getStartDate();
        LocalDate end = period.getEndDate();
        long months = ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(end)) + 1;
        if (months >= 1 && months <= 12 && start.getDayOfMonth() == 1
                && end.equals(start.plusMonths(months).minusDays(1))
                && (basis == Basis.INVENTORY ? months == 12 : months < 12)) {
            return (int) months;
        }
        throw unprocessable("INVALID_PERIOD_BASIS", "The reporting period does not match the selected baseline");
    }

    private Baseline baseline(UUID periodId, int months) {
        var ids = activities.findAllByOrganizationIdAndPeriodIdOrderByActivityDateDesc(
                        TenantContext.organizationId(), periodId)
                .stream().map(ActivityData::getId).collect(Collectors.toSet());
        if (ids.isEmpty()) throw baselineUnavailable();

        var calculated = new HashSet<UUID>();
        for (var record : emissions.findAllByActivityDataIdIn(ids)) {
            UUID id = record.getActivityDataId();
            if (!ids.contains(id) || !calculated.add(id) || record.getCo2eKg() == null
                    || record.getCo2eKg().signum() < 0) {
                throw baselineUnavailable();
            }
        }
        if (!calculated.equals(ids)) throw baselineUnavailable();

        var summary = summaries.getSummary(periodId);
        var total = summary.totalCo2eKg();
        var sources = summary.topSources();
        if (total.signum() <= 0 || total.compareTo(sumSources(sources)) != 0) throw baselineUnavailable();

        var grid = sources.stream().filter(source -> "ELECTRICITY".equals(source.category())
                && (source.subCategory() == null || source.subCategory().isBlank()
                || "GRID".equals(source.subCategory()))).toList();
        var diesel = sources.stream().filter(source -> "STATIONARY_FUEL".equals(source.category())
                && "DIESEL".equals(source.subCategory())).toList();
        return new Baseline(total, months, Map.of(
                Pool.GRID, annualCapMicroKg(sumSources(grid), months),
                Pool.DIESEL, annualCapMicroKg(sumSources(diesel), months)));
    }

    private static BigDecimal sumSources(List<SourceItem> sources) {
        return sources.stream().map(SourceItem::co2eKg).reduce(ZERO, BigDecimal::add);
    }

    private static long annualCapMicroKg(BigDecimal kg, int months) {
        return solverAmount(kg.multiply(TWELVE).movePointRight(6)
                .divide(BigDecimal.valueOf(months), 0, RoundingMode.FLOOR));
    }

    private List<Candidate> candidates(PlanRequest request, BigDecimal roof, List<Warning> warnings) {
        var entries = catalog.findAllByOrderByCodeAsc();
        if (entries.isEmpty()) throw unprocessable("EMPTY_CATALOG", "The solution catalog is empty");
        var codes = new HashSet<String>();
        var candidates = new ArrayList<Candidate>();
        boolean hasSupportedOption = false;

        for (AbatementOption entry : entries) {
            String code = entry.getCode();
            if (blank(code) || !codes.add(code)) throw invalidCatalog();
            OptionKind kind = OptionKind.find(code);
            if (kind == null) {
                warnings.add(new Warning("UNSUPPORTED_OPTION", code));
                continue;
            }
            hasSupportedOption = true;
            validateCatalogEntry(entry, kind);
            Candidate candidate = candidate(AbatementOptionDto.from(entry), kind, request, roof, warnings);
            if (candidate != null) candidates.add(candidate);
        }
        if (!hasSupportedOption) throw unprocessable("NO_SUPPORTED_OPTIONS", "The catalog has no supported solutions");
        return candidates.stream().sorted(Comparator.comparing(candidate -> candidate.option().code())).toList();
    }

    private static void validateCatalogEntry(AbatementOption entry, OptionKind kind) {
        if (!kind.unit.equals(entry.getUnit()) || kind.category != entry.getAffectedCategory()
                || blank(entry.getNameVi()) || blank(entry.getNameEn()) || blank(entry.getAssumptions())
                || blank(entry.getSource()) || !nonNegative(entry.getCapexPerUnitVnd())
                || entry.getAnnualSavingPerUnitVnd() == null || !nonNegative(entry.getAnnualCo2eReductionKgPerUnit())
                || entry.getLifetimeYears() <= 0 || entry.getMaxUnits() != null && entry.getMaxUnits().signum() < 0) {
            throw invalidCatalog();
        }
        if (kind == OptionKind.SOLAR_ROOFTOP) {
            if (entry.getConstraintType() != AbatementOption.ConstraintType.ROOF_AREA_M2
                    || entry.getConstraintPerUnit() == null || entry.getConstraintPerUnit().signum() <= 0) {
                throw invalidCatalog();
            }
        } else if (entry.getConstraintType() != null || entry.getConstraintPerUnit() != null) {
            throw invalidCatalog();
        }
    }

    private static Candidate candidate(AbatementOptionDto option, OptionKind kind, PlanRequest request,
                                       BigDecimal roof, List<Warning> warnings) {
        boolean unknownRoof = kind == OptionKind.SOLAR_ROOFTOP && roof == null;
        if (unknownRoof) warnings.add(new Warning("ROOF_UNKNOWN", null));
        if (option.annualCo2eReductionKgPerUnit().signum() == 0) {
            warnings.add(new Warning("ZERO_REDUCTION", option.code()));
            return null;
        }
        if (unknownRoof) return null;

        BigDecimal unitsPerLot = switch (kind) {
            case BIOMASS_BOILER -> request.oilBoilerTph();
            case VFD_MOTOR -> request.motorKwEach();
            case LED_LIGHTING, SOLAR_ROOFTOP -> ONE;
        };
        if (unitsPerLot.signum() == 0) return null;

        BigDecimal limit = switch (kind) {
            case BIOMASS_BOILER -> ONE;
            case LED_LIGHTING -> BigDecimal.valueOf(request.ledCount());
            case SOLAR_ROOFTOP -> roof.divideToIntegralValue(option.constraintPerUnit());
            case VFD_MOTOR -> BigDecimal.valueOf(request.motorCount());
        };
        if (option.maxUnits() != null) limit = limit.min(option.maxUnits().divideToIntegralValue(unitsPerLot));
        if (limit.signum() == 0) return null;
        if (limit.compareTo(BigDecimal.valueOf(1_000_000)) > 0) throw rangeError();

        return new Candidate(option, unitsPerLot, new SolverOption(option.code(), kind.pool, limit.intValueExact(),
                solverAmount(option.capexPerUnitVnd().multiply(unitsPerLot).movePointRight(3)),
                solverAmount(option.annualCo2eReductionKgPerUnit().multiply(unitsPerLot).movePointRight(6))));
    }

    private static void checkTotalsInRange(List<SolverOption> options) {
        BigInteger cost = BigInteger.ZERO;
        BigInteger reduction = BigInteger.ZERO;
        for (var option : options) {
            BigInteger limit = BigInteger.valueOf(option.limit());
            cost = cost.add(limit.multiply(BigInteger.valueOf(option.costMilliVnd())));
            reduction = reduction.add(limit.multiply(BigInteger.valueOf(option.reductionMicroKg())));
        }
        if (cost.compareTo(SOLVER_BOUND) > 0 || reduction.compareTo(SOLVER_BOUND) > 0) throw rangeError();
    }

    private static long solverAmount(BigDecimal scaled) {
        try {
            BigInteger amount = scaled.toBigIntegerExact();
            if (amount.signum() < 0 || amount.compareTo(SOLVER_BOUND) > 0) throw rangeError();
            return amount.longValueExact();
        } catch (ArithmeticException error) {
            throw rangeError();
        }
    }

    private static boolean nonNegative(BigDecimal value) {
        return value != null && value.signum() >= 0;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static ApiException invalidCatalog() {
        return unprocessable("INVALID_CATALOG", "Invalid solution catalog entry");
    }

    private static ApiException baselineUnavailable() {
        return unprocessable("BASELINE_UNAVAILABLE", "Calculated inventory is missing or incomplete");
    }

    static ApiException rangeError() {
        return unprocessable("PLANNER_RANGE", "Planner input or result is outside the supported range");
    }

    private static ApiException unprocessable(String code, String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
