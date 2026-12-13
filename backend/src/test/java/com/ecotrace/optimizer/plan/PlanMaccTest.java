package com.ecotrace.optimizer.plan;

import com.ecotrace.optimizer.option.AbatementOptionDto;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccBar;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccStatus;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanItem;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanTotals;
import com.ecotrace.optimizer.plan.PlannerInputs.Candidate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;

import static com.ecotrace.optimizer.plan.PlannerInputsTest.assertCode;
import static java.math.BigDecimal.ZERO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

class PlanMaccTest {
    @ParameterizedTest
    @CsvSource({
            "40000000,6000000,4000,-500000,6.67",
            "40000000,4000000,4000,0,10",
            "40000000,2000000,4000,500000,20",
            "40000000,0,4000,1000000,",
            "40000000,-2000000,4000,1500000,",
            "0,6000000,4000,-1500000,0",
            "10,0,2000,1,",
            "10,2,2000,-1,5"
    })
    void reusesD1UnitCostAndPayback(String capex, String saving, String reduction, String cost, String payback) {
        var option = option("LED_LIGHTING", capex, saving, reduction, 10);
        var item = item(option, 1, "1");
        var curve = PlanMacc.build(List.of(candidate(option)), List.of(item), totals(reduction));

        assertThat(curve.status()).isEqualTo(MaccStatus.READY);
        assertThat(curve.bars()).singleElement().satisfies(bar -> {
            assertThat(bar.code()).isEqualTo(option.code());
            assertThat(bar.lifetimeYears()).isEqualTo(10);
            assertThat(bar.startTonnes()).isEqualByComparingTo("0");
            assertThat(bar.endTonnes()).isEqualByComparingTo(bd(reduction).movePointLeft(3));
            assertThat(bar.costPerTonneCo2eVnd()).isEqualByComparingTo(cost);
            if (payback == null) assertThat(bar.simplePaybackYears()).isNull();
            else assertThat(bar.simplePaybackYears()).isEqualByComparingTo(payback);
        });
    }

    @Test
    void keepsHeightAndPaybackWhenQuantityTriples() {
        var option = option("LED_LIGHTING", "40000000", "6000000", "4000", 10);
        var curve = PlanMacc.build(List.of(candidate(option)), List.of(item(option, 3, "3")), totals("12000"));

        assertThat(curve.totalReductionTonnes()).isEqualByComparingTo("12");
        assertThat(curve.bars()).singleElement().satisfies(bar -> {
            assertThat(bar.annualReductionTonnes()).isEqualByComparingTo("12");
            assertThat(bar.costPerTonneCo2eVnd()).isEqualByComparingTo("-500000");
            assertThat(bar.simplePaybackYears()).isEqualByComparingTo("6.67");
        });
    }

    @Test
    void sortsByPublicCostAndBreaksTiesByCodeWithoutMutatingInputs() {
        var led = option("LED_LIGHTING", "40000000", "6000000", "4000", 10);
        var solar = option("SOLAR_ROOFTOP", "40000000", "6000001", "4000", 10);
        var motor = option("VFD_MOTOR", "40000000", "8000000", "4000", 10);
        var candidates = List.of(candidate(led), candidate(solar), candidate(motor));
        var items = List.of(item(led, 1, "1"), item(solar, 1, "1"), item(motor, 1, "1"));

        var curve = PlanMacc.build(candidates, items, totals("12000"));
        assertThat(items).extracting(PlanItem::code).containsExactly("LED_LIGHTING", "SOLAR_ROOFTOP", "VFD_MOTOR");
        assertThat(candidates).extracting(c -> c.option().code()).containsExactly("LED_LIGHTING", "SOLAR_ROOFTOP", "VFD_MOTOR");
        assertThat(curve.bars()).extracting(MaccBar::code).containsExactly("VFD_MOTOR", "LED_LIGHTING", "SOLAR_ROOFTOP");
        assertThat(curve.bars()).extracting(bar -> bar.endTonnes().intValueExact()).containsExactly(4, 8, 12);
        assertThatThrownBy(() -> curve.bars().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void handlesFourColumnsWithNegativeZeroAndPositiveCost() {
        var boiler = option("BIOMASS_BOILER", "2000000000", "2400000000", "804000", 15);
        var led = option("LED_LIGHTING", "40000000", "0", "4000", 10);
        var solar = option("SOLAR_ROOFTOP", "9500000", "380000", "804.31", 25);
        var motor = option("VFD_MOTOR", "1700000", "1466400", "494.96", 10);
        var curve = PlanMacc.build(List.of(candidate(boiler), candidate(led), candidate(solar), candidate(motor)),
                List.of(item(boiler, 1, "0.5"), item(led, 1, "1"), item(solar, 1, "1"), item(motor, 2, "11")),
                totals("412248.87"));

        assertThat(curve.bars()).extracting(MaccBar::code)
                .containsExactly("BIOMASS_BOILER", "VFD_MOTOR", "SOLAR_ROOFTOP", "LED_LIGHTING");
        assertThat(curve.bars().getFirst().annualReductionTonnes()).isEqualByComparingTo("402");
        assertThat(curve.bars().getFirst().costPerTonneCo2eVnd()).isEqualByComparingTo("-2819237");
        assertThat(curve.bars().getFirst().simplePaybackYears()).isEqualByComparingTo("0.83");
        assertThat(curve.bars().get(1).annualReductionTonnes()).isEqualByComparingTo("5.44456");
        assertThat(curve.bars().get(2).costPerTonneCo2eVnd()).isEqualByComparingTo("0");
        assertThat(curve.bars().getLast().costPerTonneCo2eVnd()).isEqualByComparingTo("1000000");
    }

    @Test
    void keepsEmptyPlanAndDoesNotUseUnselectedOptions() {
        var zeroReduction = option("SOLAR_ROOFTOP", "40000000", "6000000", "0", 25);
        assertThat(zeroReduction.costPerTonneCo2eVnd()).isNull();

        var empty = PlanMacc.build(List.of(candidate(zeroReduction)), List.of(), totals("0"));
        assertThat(empty.status()).isEqualTo(MaccStatus.READY);
        assertThat(empty.bars()).isEmpty();
        assertThat(empty.totalReductionTonnes()).isEqualByComparingTo("0");

        var led = option("LED_LIGHTING", "0", "0", "0.00001", 10);
        var unselectedHuge = metrics(zeroReduction, bd("9007199254740992"), bd("9007199254740992"));
        var tiny = PlanMacc.build(List.of(candidate(led), candidate(unselectedHuge)), List.of(item(led, 1, "1")),
                totals("0.00001"));
        assertThat(tiny.status()).isEqualTo(MaccStatus.READY);
        assertThat(tiny.bars()).singleElement().satisfies(bar -> {
            assertThat(bar.code()).isEqualTo("LED_LIGHTING");
            assertThat(bar.annualReductionTonnes()).isEqualByComparingTo("0.00000001");
            assertThat(bar.endTonnes()).isEqualByComparingTo("0.00000001");
        });
    }

    @Test
    void rejectsMismatchedItemsTotalsAndCatalog() {
        var led = option("LED_LIGHTING", "40000000", "6000000", "4000", 10);
        var candidate = candidate(led);
        var item = item(led, 1, "1");
        var items = List.of(item);
        var totals = totals("4000");

        assertCode(() -> PlanMacc.build(List.of(candidate), items, totals("4000.000001")), "INVALID_PLANNER_RESPONSE");
        assertCode(() -> PlanMacc.build(List.of(candidate), items, null), "INVALID_PLANNER_RESPONSE");
        assertCode(() -> PlanMacc.build(List.of(), items, totals), "INVALID_PLANNER_RESPONSE");
        assertCode(() -> PlanMacc.build(List.of(candidate), List.of(item, item), totals), "INVALID_PLANNER_RESPONSE");
        assertCode(() -> PlanMacc.build(List.of(candidate, candidate), items, totals), "INVALID_CATALOG");
        assertCode(() -> PlanMacc.build(List.of(candidate(metrics(led, null, led.simplePaybackYears()))),
                items, totals), "INVALID_CATALOG");
        assertCode(() -> PlanMacc.build(List.of(candidate(metrics(led, led.costPerTonneCo2eVnd(), null))),
                items, totals), "INVALID_CATALOG");
        assertCode(() -> PlanMacc.build(List.of(candidate(option("LED_LIGHTING", "40000000", "6000000", "2", 10))),
                items, totals), "INVALID_PLANNER_RESPONSE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"9007199254740991", "-9007199254740991", "9007199254740992", "-9007199254740992"})
    void checksJavascriptSafeIntegerForBothSigns(String signedCost) {
        var cost = bd(signedCost);
        var led = metrics(option("LED_LIGHTING", "0", "0", "4000", 10), cost, null);
        var curve = PlanMacc.build(List.of(candidate(led)), List.of(item(led, 1, "1")), totals("4000"));
        if (signedCost.endsWith("1")) {
            assertThat(curve.status()).isEqualTo(MaccStatus.READY);
            assertThat(curve.bars().getFirst().costPerTonneCo2eVnd()).isEqualByComparingTo(cost);
        } else {
            assertThat(curve.status()).isEqualTo(MaccStatus.OUT_OF_RANGE);
            assertThat(curve.bars()).isEmpty();
            assertThat(curve.totalReductionTonnes()).isNull();
        }
    }

    @Test
    void marksOutOfRangeWhenPaybackExceedsSafeInteger() {
        var led = metrics(option("LED_LIGHTING", "1", "1", "4000", 10), ZERO, bd("9007199254740992.01"));
        var curve = PlanMacc.build(List.of(candidate(led)), List.of(item(led, 1, "1")), totals("4000"));
        assertThat(curve.status()).isEqualTo(MaccStatus.OUT_OF_RANGE);
        assertThat(curve.bars()).isEmpty();
        assertThat(curve.totalReductionTonnes()).isNull();
    }

    @Test
    void rejectsCollapsedCoordinatesWithoutDiscardingTheExactTotalCheck() {
        var led = option("LED_LIGHTING", "0", "0", "900000000000", 10);
        var solar = option("SOLAR_ROOFTOP", "0", "0", "0.00001", 25);
        var candidates = List.of(candidate(led), candidate(solar));
        var items = List.of(item(led, 1, "1"), item(solar, 1, "1"));
        var curve = PlanMacc.build(candidates, items, totals("900000000000.00001"));
        assertThat(curve.status()).isEqualTo(MaccStatus.OUT_OF_RANGE);
        assertThat(curve.bars()).isEmpty();
        assertThat(curve.totalReductionTonnes()).isNull();
        assertCode(() -> PlanMacc.build(candidates, items, totals("900000000000")), "INVALID_PLANNER_RESPONSE");
    }

    private static AbatementOptionDto option(String code, String capex, String saving, String reduction, int life) {
        var option = switch (code) {
            case "LED_LIGHTING" -> PlannerInputsTest.led(null);
            case "VFD_MOTOR" -> PlannerInputsTest.mill(null);
            case "SOLAR_ROOFTOP" -> PlannerInputsTest.solar();
            case "BIOMASS_BOILER" -> PlannerInputsTest.boiler();
            default -> throw new IllegalArgumentException(code);
        };
        when(option.getCapexPerUnitVnd()).thenReturn(bd(capex));
        when(option.getAnnualSavingPerUnitVnd()).thenReturn(bd(saving));
        when(option.getAnnualCo2eReductionKgPerUnit()).thenReturn(bd(reduction));
        when(option.getLifetimeYears()).thenReturn(life);
        return AbatementOptionDto.from(option);
    }

    private static AbatementOptionDto metrics(AbatementOptionDto base, BigDecimal cost, BigDecimal payback) {
        return new AbatementOptionDto(base.code(), base.nameVi(), base.nameEn(), base.unit(), base.affectedCategory(),
                base.capexPerUnitVnd(), base.annualSavingPerUnitVnd(), base.annualCo2eReductionKgPerUnit(),
                base.lifetimeYears(), base.maxUnits(), base.constraintType(), base.constraintPerUnit(),
                payback, cost, base.assumptions(), base.source(), base.assumption());
    }

    private static Candidate candidate(AbatementOptionDto option) {
        return new Candidate(option, BigDecimal.ONE, null);
    }

    private static PlanItem item(AbatementOptionDto option, int lots, String quantity) {
        var units = bd(quantity);
        return new PlanItem(option.code(), option.nameVi(), option.nameEn(), lots, units, option.unit(),
                units.multiply(option.capexPerUnitVnd()), units.multiply(option.annualSavingPerUnitVnd()),
                units.multiply(option.annualCo2eReductionKgPerUnit()), ZERO,
                option.assumption(), option.assumptions(), option.source());
    }

    private static PlanTotals totals(String reduction) {
        return new PlanTotals(ZERO, null, ZERO, bd(reduction), ZERO, null, null, null);
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
