package com.ecotrace.optimizer.plan;

import com.ecotrace.optimizer.option.AbatementOptionDto;
import com.ecotrace.optimizer.plan.PlannerDtos.Basis;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccBar;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccStatus;
import com.ecotrace.optimizer.plan.PlannerDtos.Mode;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanItem;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanRequest;
import com.ecotrace.optimizer.plan.PlannerDtos.Pool;
import com.ecotrace.optimizer.plan.PlannerDtos.Selection;
import com.ecotrace.optimizer.plan.PlannerDtos.SolverOption;
import com.ecotrace.optimizer.plan.PlannerDtos.SolverRequest;
import com.ecotrace.optimizer.plan.PlannerDtos.SolverResponse;
import com.ecotrace.optimizer.plan.PlannerDtos.Status;
import com.ecotrace.optimizer.plan.PlannerDtos.Warning;
import com.ecotrace.optimizer.plan.PlannerInputs.Candidate;
import com.ecotrace.optimizer.plan.PlannerInputs.Snapshot;
import com.ecotrace.optimizer.plan.PlannerInputs.Target;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static com.ecotrace.optimizer.plan.PlannerInputsTest.FACILITY;
import static com.ecotrace.optimizer.plan.PlannerInputsTest.PERIOD;
import static com.ecotrace.optimizer.plan.PlannerInputsTest.assertCode;
import static java.math.BigDecimal.ONE;
import static java.math.BigDecimal.ZERO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class PlannerServiceTest {
    private final PlannerInputs inputs = mock(PlannerInputs.class);
    private final PlannerClient client = mock(PlannerClient.class);
    private final PlannerService service = new PlannerService(inputs, client);
    private final Candidate led = new Candidate(AbatementOptionDto.from(PlannerInputsTest.led(null)), ONE,
            new SolverOption("LED_LIGHTING", Pool.GRID, 100, 300_000_000L, 66_819_600L));
    private final Candidate solar = solarCandidate();
    private final Candidate motor = new Candidate(AbatementOptionDto.from(PlannerInputsTest.mill(null)), BigDecimal.TEN,
            new SolverOption("VFD_MOTOR", Pool.GRID, 3, 17_000_000_000L, 4_949_600_000L));

    @Test
    void computesFullPlanFromCatalogAndSharesGridCap() {
        var request = PlannerInputsTest.request("100000000", Basis.INVENTORY, "60", 3, "10", "0");
        fixture(request, List.of(led, solar, motor), 247_480_000_000L, new Target(BigDecimal.TEN, 24_748_000_000L, 2030));
        when(client.solve(any())).thenReturn(new SolverResponse(Status.OPTIMAL, List.of(
                new Selection("LED_LIGHTING", 100), new Selection("SOLAR_ROOFTOP", 2), new Selection("VFD_MOTOR", 3))));
        var plan = service.plan(PERIOD, request);
        assertThat(plan.assumption()).isTrue();
        assertThat(plan.warnings()).containsExactly(new Warning("ASSUMED_DATA", null));
        assertThat(plan.items().getLast().units()).isEqualByComparingTo("30");
        assertThat(plan.items().getLast().lots()).isEqualTo(3);
        assertThat(plan.totals().investmentVnd()).isEqualByComparingTo("100000000");
        assertThat(plan.totals().unspentVnd()).isEqualByComparingTo("0");
        assertThat(plan.totals().annualSavingVnd()).isEqualByComparingTo("68554200");
        assertThat(plan.totals().annualReductionKg()).isEqualByComparingTo("23139.38");
        assertThat(plan.totals().roofUsedM2()).isEqualByComparingTo("12");
        assertThat(plan.totals().simplePaybackYears()).isEqualByComparingTo("1.46");
        assertThat(plan.totals().remainingKg()).isEqualByComparingTo("224340.62");
        assertThat(plan.totals().reductionPct()).isEqualByComparingTo("9.35");
        assertThat(plan.targetMet()).isFalse();
        assertThat(plan.targetYear()).isEqualTo(2030);
        assertThat(plan.items()).extracting(PlanItem::code)
                .containsExactly("LED_LIGHTING", "SOLAR_ROOFTOP", "VFD_MOTOR");
        var curve = plan.macc();
        assertThat(curve.status()).isEqualTo(MaccStatus.READY);
        assertThat(curve.bars()).hasSize(3);
        assertBar(curve.bars().get(0), "VFD_MOTOR", 10, "14.8488", "0", "14.8488", "-2619202", "1.16");
        assertBar(curve.bars().get(1), "LED_LIGHTING", 10, "6.68196", "14.8488", "21.53076", "-2513694", "1.52");
        assertBar(curve.bars().get(2), "SOLAR_ROOFTOP", 25, "1.60862", "21.53076", "23.13938", "-2490209", "3.99");
        assertThat(curve.totalReductionTonnes()).isEqualByComparingTo("23.13938");
        verify(inputs).load(PERIOD, request);
        verify(client).solve(new SolverRequest(Mode.MAX_REDUCTION, 100_000_000_000L,
                Map.of(Pool.GRID, 247_480_000_000L, Pool.DIESEL, 0L), null,
                List.of(led.solverOption(), solar.solverOption(), motor.solverOption())));
        verifyNoMoreInteractions(inputs, client);
    }

    @Test
    void handlesOneLedAndEmptyPlan() {
        var request = PlannerInputsTest.request("300000", Basis.INVENTORY, "60", 0, "0", "0");
        fixture(request, List.of(led), 247_480_000_000L, null);
        when(client.solve(any())).thenReturn(new SolverResponse(Status.OPTIMAL, List.of(new Selection("LED_LIGHTING", 1))));
        var single = service.plan(PERIOD, request);
        assertThat(single.totals().annualReductionKg()).isEqualByComparingTo("66.8196");
        assertThat(single.totals().simplePaybackYears()).isEqualByComparingTo("1.52");
        fixture(request, List.of(), 247_480_000_000L, null);
        var empty = service.plan(PERIOD, request);
        assertThat(empty.items()).isEmpty();
        assertThat(empty.warnings()).containsExactly(new Warning("NO_SELECTION", null));
        assertThat(empty.totals().unspentVnd()).isEqualByComparingTo("300000");
        assertThat(empty.totals().simplePaybackYears()).isNull();
        assertThat(empty.macc().status()).isEqualTo(MaccStatus.READY);
        assertThat(empty.macc().totalReductionTonnes()).isEqualByComparingTo("0");
        assertThat(empty.macc().bars()).isEmpty();
        verify(client).solve(any());
        verifyNoMoreInteractions(client);
    }

    @Test
    void omitsPaybackIfSavingsAreZeroOrNegative() {
        var request = PlannerInputsTest.request("300000", Basis.EQUIPMENT_ONLY, "60", 0, "0", "0");
        for (BigDecimal saving : List.of(ZERO, ONE.negate())) {
            var option = PlannerInputsTest.led(null);
            when(option.getAnnualSavingPerUnitVnd()).thenReturn(saving);
            fixture(request, List.of(new Candidate(AbatementOptionDto.from(option), ONE,
                    led.solverOption())), null, null);
            when(client.solve(any())).thenReturn(new SolverResponse(Status.FEASIBLE, List.of(new Selection("LED_LIGHTING", 1))));
            var response = service.plan(PERIOD, request);
            assertThat(response.totals().annualSavingVnd()).isEqualByComparingTo(saving);
            assertThat(response.totals().simplePaybackYears()).isNull();
            assertThat(response.totals().reductionPct()).isNull();
            assertThat(response.warnings()).contains(new Warning("OPTIMUM_UNPROVEN", null));
            assertThat(response.macc().status()).isEqualTo(MaccStatus.READY);
            assertThat(response.macc().bars().getFirst().simplePaybackYears()).isNull();
        }
    }

    @Test
    void validatesSelectionsIncludingCumulativeExcessAcrossSamePool() {
        var request = PlannerInputsTest.request("100000000", Basis.INVENTORY, "60", 0, "0", "0");
        fixture(request, List.of(led, solar), 850_000_000L, null);
        for (var selection : List.of(
                List.of(new Selection("OTHER", 1)),
                List.of(new Selection("LED_LIGHTING", 0)),
                List.of(new Selection("LED_LIGHTING", 101)),
                List.of(new Selection("LED_LIGHTING", 1), new Selection("LED_LIGHTING", 1)),
                List.of(new Selection("SOLAR_ROOFTOP", 1), new Selection("LED_LIGHTING", 1)),
                List.of(new Selection("LED_LIGHTING", 1), new Selection("SOLAR_ROOFTOP", 1)))) {
            when(client.solve(any())).thenReturn(new SolverResponse(Status.OPTIMAL, selection));
            assertCode(() -> service.plan(PERIOD, request), "INVALID_PLANNER_RESPONSE");
        }
    }

    @Test
    void rejectsOverBudgetAndZeroCapWhileNoBaselineHasNoCap() {
        var outOfBudget = PlannerInputsTest.request("299999", Basis.EQUIPMENT_ONLY, "60", 0, "0", "0");
        var budget = PlannerInputsTest.request("300000", Basis.EQUIPMENT_ONLY, "60", 0, "0", "0");
        fixture(outOfBudget, List.of(led), null, null);
        when(client.solve(any())).thenReturn(new SolverResponse(Status.OPTIMAL, List.of(new Selection("LED_LIGHTING", 1))));
        assertCode(() -> service.plan(PERIOD, outOfBudget), "INVALID_PLANNER_RESPONSE");
        fixture(budget, List.of(led), null, null);
        assertThat(service.plan(PERIOD, budget).items()).hasSize(1);
        fixture(budget, List.of(led), 0L, null);
        assertCode(() -> service.plan(PERIOD, budget), "INVALID_PLANNER_RESPONSE");
    }

    @Test
    void distinguishesUnreachableTargetFromPlanWithZeroInvestment() {
        var request = new PlanRequest(FACILITY, Mode.MIN_COST, new BigDecimal("300000"),
                Basis.INVENTORY, null, 1, 0, ZERO, ZERO, BigDecimal.TEN);
        var target = new Target(BigDecimal.TEN, 24_748_000_000L, null);
        fixture(request, List.of(), 247_480_000_000L, target);
        var impossible = service.plan(PERIOD, request);
        verifyNoInteractions(client);
        assertThat(impossible.status()).isEqualTo(Status.INFEASIBLE);
        assertThat(impossible.targetMet()).isFalse();
        assertThat(impossible.totals()).isNull();
        assertThat(impossible.macc()).isNull();

        fixture(request, List.of(led), 247_480_000_000L, target);
        when(client.solve(any())).thenReturn(new SolverResponse(Status.OPTIMAL, List.of(new Selection("LED_LIGHTING", 1))));
        assertCode(() -> service.plan(PERIOD, request), "INVALID_PLANNER_RESPONSE");
        when(client.solve(any())).thenReturn(new SolverResponse(Status.INFEASIBLE, List.of(new Selection("LED_LIGHTING", 1))));
        assertCode(() -> service.plan(PERIOD, request), "INVALID_PLANNER_RESPONSE");
    }

    @Test
    void keepsAnnualReductionInMaccOnAProjectedMinimumCostPlan() {
        var request = new PlanRequest(FACILITY, Mode.MIN_COST, null, Basis.PROJECT_MONTHS,
                null, 100, 0, ZERO, ZERO, BigDecimal.TEN);
        var target = new Target(BigDecimal.TEN, 60_000_000L, null);
        fixture(request, List.of(led), 600_000_000L, target);
        when(client.solve(any())).thenReturn(new SolverResponse(Status.OPTIMAL,
                List.of(new Selection("LED_LIGHTING", 1))));

        var result = service.plan(PERIOD, request);
        assertThat(result.targetMet()).isTrue();
        assertThat(result.projectedFromMonths()).isEqualTo(3);
        assertThat(result.budgetVnd()).isNull();
        assertThat(result.macc().totalReductionTonnes()).isEqualByComparingTo("0.0668196");
        assertThat(result.macc().bars()).singleElement().satisfies(bar ->
                assertBar(bar, "LED_LIGHTING", 10, "0.0668196", "0", "0.0668196", "-2513694", "1.52"));
    }

    @Test
    void preservesD3TotalsWhenCostPerTonneExceedsDisplayRange() {
        var option = PlannerInputsTest.led(null);
        when(option.getCapexPerUnitVnd()).thenReturn(new BigDecimal("1000000000000"));
        when(option.getAnnualSavingPerUnitVnd()).thenReturn(ZERO);
        when(option.getAnnualCo2eReductionKgPerUnit()).thenReturn(new BigDecimal("0.0001"));
        var hugeCost = new Candidate(AbatementOptionDto.from(option), ONE,
                new SolverOption("LED_LIGHTING", Pool.GRID, 1, 1_000_000_000_000_000L, 100));
        var request = PlannerInputsTest.request("1000000000000", Basis.EQUIPMENT_ONLY, "0", 0, "0", "0");
        fixture(request, List.of(hugeCost), null, null);
        when(client.solve(any())).thenReturn(new SolverResponse(Status.OPTIMAL,
                List.of(new Selection("LED_LIGHTING", 1))));

        var result = service.plan(PERIOD, request);
        assertThat(result.status()).isEqualTo(Status.OPTIMAL);
        assertThat(result.totals().investmentVnd()).isEqualByComparingTo("1000000000000");
        assertThat(result.totals().annualReductionKg()).isEqualByComparingTo("0.0001");
        assertThat(result.macc().status()).isEqualTo(MaccStatus.OUT_OF_RANGE);
        assertThat(result.macc().bars()).isEmpty();
        assertThat(result.macc().totalReductionTonnes()).isNull();
    }

    private void fixture(PlanRequest request, List<Candidate> candidates, Long grid, Target target) {
        var solverRequest = new SolverRequest(request.mode(),
                request.budgetVnd() == null ? null : request.budgetVnd().movePointRight(3).longValueExact(),
                grid == null ? null : Map.of(Pool.GRID, grid, Pool.DIESEL, 0L),
                request.mode() == Mode.MIN_COST ? target.microKg() : null,
                candidates.stream().map(Candidate::solverOption).toList());
        when(inputs.load(PERIOD, request)).thenReturn(new Snapshot(request.roofAreaM2(),
                grid == null ? null : BigDecimal.valueOf(grid, 6),
                request.basis() == Basis.PROJECT_MONTHS ? 3 : null, target, List.of(), candidates, solverRequest));
    }

    private static Candidate solarCandidate() {
        var option = PlannerInputsTest.solar();
        when(option.getLifetimeYears()).thenReturn(25);
        return new Candidate(AbatementOptionDto.from(option), ONE,
                new SolverOption("SOLAR_ROOFTOP", Pool.GRID, 10, 9_500_000_000L, 804_310_000L));
    }

    private static void assertBar(MaccBar bar, String code, int life, String width, String start, String end,
                                  String cost, String payback) {
        assertThat(bar.code()).isEqualTo(code);
        assertThat(bar.lifetimeYears()).isEqualTo(life);
        assertThat(bar.annualReductionTonnes()).isEqualByComparingTo(width);
        assertThat(bar.startTonnes()).isEqualByComparingTo(start);
        assertThat(bar.endTonnes()).isEqualByComparingTo(end);
        assertThat(bar.costPerTonneCo2eVnd()).isEqualByComparingTo(cost);
        assertThat(bar.simplePaybackYears()).isEqualByComparingTo(payback);
    }
}
