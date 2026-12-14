package com.ecotrace.optimizer.plan;

import com.ecotrace.optimizer.plan.PlanExplanationDtos.ChoiceResponse;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Focus;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Layout;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.PlanExplanation;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Source;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanResponse;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.math.BigDecimal;

import static com.ecotrace.optimizer.plan.PlanExplanationFixture.standard;
import static com.ecotrace.optimizer.plan.PlanExplanationFixture.totals;
import static com.ecotrace.optimizer.plan.PlanExplanationFixture.variant;
import static org.assertj.core.api.Assertions.assertThat;

class PlanExplanationRendererTest {
    @Test
    void rendersTheStandardVietnameseAndEnglishOutputVerbatim() throws Exception {
        var fixture = standard();
        assertThat(render(fixture.plan(), Focus.PAYBACK)).isEqualTo(fixture.explanation());
    }

    @Test
    void identifiesOneLedFixtureAndKeepsOtherOptionsOutOfTheDescription() throws Exception {
        var plan = single("LED_LIGHTING", "1", "66.8196", 300_000, -2_513_694);
        var text = render(plan, Focus.NONE);
        assertThat(text.textVi()).contains("thay 1 bộ đèn bằng đèn LED", "0,07 tấn CO₂e/năm", "−2.513.694 đồng/tấn")
                .doesNotContain("động cơ", "lắp 2 kWp");
        assertThat(text.textEn()).contains("1 light fixture with LEDs");
    }

    @Test
    void usesInputBudgetInvestmentAndBudgetRemainderInTheirOwnRoles() throws Exception {
        var plan = variant(node -> {
            node.put("budgetVnd", 50_000_000);
            node.withArray("items").remove(1);
            node.remove("macc");
            totals(node).put("investmentVnd", 49_900_000).put("unspentVnd", 100_000)
                    .put("annualReductionKg", decimal("13440.6388"));
        });
        assertThat(render(plan, Focus.UNSPENT).textVi()).contains(
                "Với ngân sách 50 triệu đồng", "Vốn đầu tư 49.900.000 đồng",
                "13,44 tấn CO₂e/năm", "Ngân sách còn dư 100.000 đồng");
    }

    @Test
    void zeroRoofDoesNotDescribeTheSolarOption() throws Exception {
        var plan = variant(node -> {
            node.put("roofAreaM2", 0);
            node.withArray("items").remove(1);
            node.remove("macc");
            totals(node).put("investmentVnd", 81_000_000).put("unspentVnd", 19_000_000)
                    .put("roofUsedM2", 0).put("annualReductionKg", decimal("21530.76"));
        });
        assertThat(render(plan, Focus.UNSPENT).textVi()).contains("21,53 tấn", "Ngân sách còn dư 19 triệu đồng")
                .doesNotContain("điện mặt trời");
    }

    @ParameterizedTest
    @CsvSource({"120000000,119000000,24748,1", "200000000,176000000,29573.86,24"})
    void aLargerBudgetRetainsTheActualInvestmentAndLabelsAnExceededSavedBudget(
            int budget, int investment, String kg, int millionsLeft) throws Exception {
        var plan = variant(node -> {
            node.put("budgetVnd", budget).put("targetMet", true).remove("macc");
            node.withArray("warnings").addObject().put("code", "ABOVE_SAVED_BUDGET");
            totals(node).put("investmentVnd", investment).put("unspentVnd", budget - investment)
                    .put("annualReductionKg", decimal(kg));
        });
        assertThat(render(plan, Focus.UNSPENT).textVi()).contains("Vốn đầu tư " + (investment / 1_000_000) + " triệu đồng",
                "Ngân sách còn dư " + millionsLeft + " triệu đồng", "Phương án đạt mục tiêu giảm 10% vào năm 2030",
                "Ngân sách thử cao hơn ngân sách đã lưu.");
    }

    @ParameterizedTest
    @CsvSource({"true,OPTIMAL", "false,OPTIMAL", "true,FEASIBLE"})
    void distinguishesMinCostTargetsSavedInD2FromExplicitTargets(boolean saved, String status) throws Exception {
        var plan = variant(node -> {
            node.put("mode", "MIN_COST").put("status", status).put("targetMet", true);
            node.remove("budgetVnd");
            if (!saved) node.remove("targetYear");
            ((ObjectNode) node.withArray("items").get(1)).put("lots", 4).put("units", 4);
            totals(node).put("investmentVnd", 119_000_000).put("annualReductionKg", 24_748).put("reductionPct", 10);
        });
        var text = render(plan, Focus.NONE).textVi();
        assertThat(text).contains("119 triệu đồng", "lắp 4 kWp", "24,75 tấn CO₂e/năm")
                .doesNotContain("Trần đầu tư");
        if (saved) assertThat(text).contains("vào năm 2030");
        else assertThat(text).doesNotContain("2030");
        if ("FEASIBLE".equals(status)) assertThat(text).contains("Chưa chứng minh được");
        else assertThat(text).contains("phương án có vốn đầu tư thấp nhất");
    }

    @Test
    void targetInfeasibleHasItsOwnNotice() throws Exception {
        var plan = variant(node -> {
            node.put("mode", "MIN_COST").put("status", "INFEASIBLE");
            node.remove("totals");
            node.remove("macc");
            node.putArray("items");
        });
        var choice = new ChoiceResponse(Source.TEMPLATE, Layout.NOTICE, Focus.NONE);
        assertThat(PlanExplanationRenderer.render(plan, choice).textVi())
                .contains("Không có phương án đạt mục tiêu giảm 10% vào năm 2030",
                        "Hãy xem lại trần đầu tư 100 triệu đồng")
                .doesNotContain("hoàn vốn", "chi phí giảm", "lắp");
    }

    @Test
    void equipmentOnlyAndProjectedBasisCommunicateDifferentLimits() throws Exception {
        var equipment = variant(node -> node.put("basis", "EQUIPMENT_ONLY"));
        assertThat(render(equipment, Focus.NONE).textVi()).contains("chỉ xét thiết bị")
                .doesNotContain("9,35%", "mục tiêu", "2030");
        var projected = variant(node -> node.put("basis", "PROJECT_MONTHS").put("projectedFromMonths", 6));
        assertThat(render(projected, Focus.NONE).textEn()).contains("23.14 t CO₂e/year", "6 months of data");
    }

    @Test
    void feasibleMaximumReductionDoesNotClaimOptimality() throws Exception {
        var text = render(variant(node -> node.put("status", "FEASIBLE")), Focus.NONE).textVi();
        assertThat(text).contains("khả thi", "Chưa chứng minh được đây là mức giảm cao nhất")
                .doesNotContain("phương án này giảm phát thải nhiều nhất");
    }

    @ParameterizedTest
    @CsvSource({"9.999999,'9,999999 kg'", "10,'0,01 tấn'", "4,'4 kg'"})
    void formatsKilogramsAndTonnesAtDisplayBoundary(String kg, String expected) throws Exception {
        var plan = single("BIOMASS_BOILER", "0.5", kg, 40_000_000, 1_000_000);
        assertThat(render(plan, Focus.NONE).textVi()).contains(expected, "0,5 tấn hơi/giờ",
                "1.000.000 đồng/tấn CO₂e", "Vốn đầu tư phân bổ mỗi năm lớn hơn");
    }

    @ParameterizedTest
    @CsvSource({"0.0049,'< 0,01%'", "9.9999,'9,9999%'", "10,'dưới 10%'"})
    void preservesAMissedTargetNearDisplayCutoffs(String percent, String expected) throws Exception {
        var plan = variant(node -> totals(node).put("reductionPct", decimal(percent)));
        assertThat(render(plan, Focus.NONE).textVi()).contains(expected, "Phương án chưa đạt mục tiêu");
    }

    @Test
    void keepsZeroPaybackAndDistinguishesRoundedZeroCost() throws Exception {
        var plan = single("LED_LIGHTING", "1", "4", 0, 0);
        var text = render(plan, Focus.PAYBACK);
        assertThat(text.textVi()).contains("Vốn đầu tư 0 đồng", "hoàn vốn đơn giản của cả kế hoạch là 0 năm",
                "Chi phí mỗi tấn sau khi làm tròn là 0 đồng.");
    }

    @Test
    void omitsUnavailablePaybackAndMaccRatherThanFillingZeros() throws Exception {
        var plan = variant(node -> {
            totals(node).put("annualSavingVnd", -1).remove("simplePaybackYears");
            node.putObject("macc").put("status", "OUT_OF_RANGE").putArray("bars");
        });
        assertThat(render(plan, Focus.NONE).textEn()).doesNotContain("payback", "abatement cost");
    }

    @Test
    void validatesCostOrderingAndReferencesAndUsesFirstCodeOnTie() throws Exception {
        var tie = variant(node -> {
            var bars = ((ObjectNode) node.get("macc")).withArray("bars");
            var vfd = (ObjectNode) bars.remove(0);
            vfd.put("costPerTonneCo2eVnd", -2_513_694);
            bars.insert(1, vfd);
        });
        assertThat(render(tie, Focus.NONE).textVi()).contains("−2.513.694 đồng/tấn CO₂e (Đèn LED)")
                .doesNotContain("duy nhất");
        var wrongOrder = variant(node -> {
            var bars = ((ObjectNode) node.get("macc")).withArray("bars");
            bars.add(bars.remove(0));
        });
        assertThat(render(wrongOrder, Focus.NONE).textEn()).doesNotContain("abatement cost");
        var wrongReference = variant(node -> {
            var bars = ((ObjectNode) node.get("macc")).withArray("bars");
            ((ObjectNode) bars.get(0)).put("code", "BIOMASS_BOILER");
        });
        assertThat(render(wrongReference, Focus.NONE).textEn()).doesNotContain("abatement cost");
    }

    @Test
    void independentTwoMeasureExampleKeepsItsOwnInputFacts() throws Exception {
        var plan = variant(node -> {
            node.remove("macc");
            node.withArray("items").remove(2);
            ((ObjectNode) node.withArray("items").get(0)).put("annualReductionKg", 4000);
            ((ObjectNode) node.withArray("items").get(1)).put("annualReductionKg", 7000);
            totals(node).put("annualReductionKg", 11_000);
        });
        assertThat(render(plan, Focus.MAIN_REDUCTION).textVi()).contains("Vốn đầu tư 100 triệu đồng",
                "dự kiến giảm 11 tấn CO₂e/năm", "bộ đèn", "điện mặt trời áp mái", "đóng góp 7 tấn")
                .doesNotContain("biến tần", "23,14");
    }

    @Test
    void groupsCautionsOnceInThePrescribedOrder() throws Exception {
        var plan = variant(node -> {
            node.put("basis", "PROJECT_MONTHS").put("projectedFromMonths", 1);
            var warnings = node.withArray("warnings");
            for (String code : new String[]{"ROOF_UNKNOWN", "ZERO_REDUCTION", "UNSUPPORTED_OPTION", "ROOF_CAPPED",
                    "ABOVE_SAVED_BUDGET", "ASSUMED_DATA"}) warnings.addObject().put("code", code);
        });
        assertThat(render(plan, Focus.NONE).textEn()).containsSubsequence(
                "uses assumed data", "1 month of data", "exceeds the saved budget", "saved roof limit",
                "A roof area is needed", "Some measures were excluded");
    }

    private static PlanExplanation render(PlanResponse plan, Focus focus) {
        return PlanExplanationRenderer.render(plan, new ChoiceResponse(Source.TEMPLATE, Layout.OUTCOME_FIRST, focus));
    }

    private static PlanResponse single(String code, String units, String kg, int investment, int cost) throws IOException {
        return variant(node -> {
            node.put("budgetVnd", investment);
            node.putArray("items").addObject().put("code", code).put("lots", 1)
                    .put("units", decimal(units)).put("annualReductionKg", decimal(kg));
            node.putObject("macc").put("status", "READY").putArray("bars").addObject()
                    .put("code", code).put("costPerTonneCo2eVnd", cost);
            totals(node).put("investmentVnd", investment).put("annualReductionKg", decimal(kg))
                    .put("simplePaybackYears", investment == 0 ? 0 : 1);
        });
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value);
    }
}
