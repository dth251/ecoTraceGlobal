package com.ecotrace.optimizer.plan;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class PlannerDtos {
    private PlannerDtos() {}

    public enum Mode { MAX_REDUCTION, MIN_COST }
    public enum Basis { INVENTORY, PROJECT_MONTHS, EQUIPMENT_ONLY }
    public enum Status { OPTIMAL, FEASIBLE, INFEASIBLE }
    public enum Pool { GRID, DIESEL }

    public record PlanRequest(
            @NotNull UUID facilityId,
            @NotNull Mode mode,
            @DecimalMin("0") @DecimalMax("10000000000000") @Digits(integer = 14, fraction = 0) BigDecimal budgetVnd,
            @NotNull Basis basis,
            @DecimalMin("0") @DecimalMax("1000000") @Digits(integer = 7, fraction = 2) BigDecimal roofAreaM2,
            @NotNull @Min(0) @Max(1000000) Integer ledCount,
            @NotNull @Min(0) @Max(10000) Integer motorCount,
            @NotNull @DecimalMin("0") @DecimalMax("10000") @Digits(integer = 5, fraction = 1) BigDecimal motorKwEach,
            @NotNull @DecimalMin("0") @DecimalMax("1000") @Digits(integer = 4, fraction = 1) BigDecimal oilBoilerTph,
            @DecimalMin(value = "0", inclusive = false) @DecimalMax("100")
            @Digits(integer = 3, fraction = 2) BigDecimal targetReductionPct
    ) {}

    public record Warning(String code, String optionCode) {}

    public record PlanItem(
            String code, String nameVi, String nameEn, int lots, BigDecimal units, String unit,
            BigDecimal investmentVnd, BigDecimal annualSavingVnd, BigDecimal annualReductionKg,
            BigDecimal roofUsedM2, boolean assumption, String assumptions, String source
    ) {}

    public record PlanTotals(
            BigDecimal investmentVnd, BigDecimal unspentVnd, BigDecimal annualSavingVnd,
            BigDecimal annualReductionKg, BigDecimal roofUsedM2, BigDecimal simplePaybackYears,
            BigDecimal remainingKg, BigDecimal reductionPct
    ) {}

    public enum MaccStatus { READY, OUT_OF_RANGE }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MaccBar(
            String code, int lifetimeYears, BigDecimal annualReductionTonnes,
            BigDecimal startTonnes, BigDecimal endTonnes, BigDecimal costPerTonneCo2eVnd,
            BigDecimal simplePaybackYears
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MaccCurve(MaccStatus status, List<MaccBar> bars, BigDecimal totalReductionTonnes) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PlanResponse(
            UUID periodId, UUID facilityId, Mode mode, Basis basis, Status status,
            BigDecimal budgetVnd, BigDecimal roofAreaM2, BigDecimal baselineKg, Integer projectedFromMonths,
            BigDecimal targetReductionPct, BigDecimal targetKg, Integer targetYear, Boolean targetMet,
            boolean assumption, List<Warning> warnings, List<PlanItem> items, PlanTotals totals, MaccCurve macc
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SolverRequest(
            Mode mode,
            @JsonProperty("budget_milli_vnd") Long budgetMilliVnd,
            @JsonProperty("caps_micro_kg") Map<Pool, Long> capsMicroKg,
            @JsonProperty("target_micro_kg") Long targetMicroKg,
            List<SolverOption> options
    ) {}

    public record SolverOption(
            String code, Pool pool, int limit,
            @JsonProperty("cost_milli_vnd") long costMilliVnd,
            @JsonProperty("reduction_micro_kg") long reductionMicroKg
    ) {}

    public record SolverResponse(Status status, List<Selection> selection) {}
    public record Selection(String code, Integer lots) {}
}
