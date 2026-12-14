package com.ecotrace.optimizer.plan;

import com.ecotrace.common.exception.ApiException;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ChoiceRequest;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ChoiceResponse;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ExplainedPlan;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Focus;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Layout;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Source;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.Optional;

import static com.ecotrace.optimizer.plan.PlanExplanationFixture.JSON;
import static com.ecotrace.optimizer.plan.PlanExplanationFixture.read;
import static com.ecotrace.optimizer.plan.PlanExplanationFixture.request;
import static com.ecotrace.optimizer.plan.PlanExplanationFixture.standard;
import static com.ecotrace.optimizer.plan.PlanExplanationFixture.totals;
import static com.ecotrace.optimizer.plan.PlanExplanationFixture.variant;
import static com.ecotrace.optimizer.plan.PlannerInputsTest.assertCode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class PlanExplanationServiceTest {
    private final PlannerService planner = mock(PlannerService.class);
    private final PlanExplanationClient client = mock(PlanExplanationClient.class);
    private final PlanExplanationService service = new PlanExplanationService(planner, client);

    @Test
    void solvesExactlyOnceAndPreservesThePlanWithTheExactBilingualTemplate() throws Exception {
        var fixture = standard();
        var input = request();
        var plan = fixture.plan();
        when(planner.plan(plan.periodId(), input)).thenReturn(plan);
        when(client.choose(any())).thenReturn(Optional.of(
                JSON.readValue(read("choice-template.json"), ChoiceResponse.class)));

        var actual = service.explain(plan.periodId(), input);

        assertThat(actual.plan()).isSameAs(plan);
        assertThat(actual.explanation()).isEqualTo(fixture.explanation());
        verify(planner).plan(plan.periodId(), input);
        var capture = ArgumentCaptor.forClass(ChoiceRequest.class);
        verify(client).choose(capture.capture());
        assertThat(JSON.<JsonNode>valueToTree(capture.getValue())).isEqualTo(JSON.readTree(read("choice-request.json")));
        verifyNoMoreInteractions(planner, client);
    }

    @Test
    void validGeminiChoiceChangesOrderAndFocusWithoutChangingFacts() throws Exception {
        var plan = standard().plan();
        when(client.choose(any())).thenReturn(Optional.of(new ChoiceResponse(Source.GEMINI, Layout.ACTIONS_FIRST, Focus.ROOF_USE)));

        var actual = explain(plan);

        assertThat(actual.plan()).isSameAs(plan);
        assertThat(actual.explanation().source()).isEqualTo(Source.GEMINI);
        assertThat(actual.explanation().textVi()).containsSubsequence("Kế hoạch gồm", "Vốn đầu tư 100 triệu đồng");
        assertThat(actual.explanation().textVi()).contains("12 m² trong 60 m²", "−2.619.202 đồng/tấn CO₂e");
        assertThat(actual.explanation().textVi()).doesNotContain("hoàn vốn");
    }

    @Test
    void acceptsGeminiEvenWhenTheResponseMatchesTheDefault() throws Exception {
        when(client.choose(any())).thenReturn(Optional.of(new ChoiceResponse(Source.GEMINI, Layout.OUTCOME_FIRST, Focus.PAYBACK)));
        var fixture = standard();
        var actual = explain(fixture.plan());
        assertThat(actual.explanation().source()).isEqualTo(Source.GEMINI);
        assertThat(actual.explanation().textVi()).isEqualTo(fixture.explanation().textVi());
        assertThat(actual.explanation().textEn()).isEqualTo(fixture.explanation().textEn());
    }

    @ParameterizedTest
    @EnumSource(Source.class)
    void rejectsInvalidFocusOrNonDefaultFallbackChoice(Source source) throws Exception {
        when(client.choose(any())).thenReturn(Optional.of(new ChoiceResponse(source, Layout.ACTIONS_FIRST,
                source == Source.GEMINI ? Focus.UNSPENT : Focus.MAIN_REDUCTION)));
        var fixture = standard();
        var actual = explain(fixture.plan());
        assertThat(actual.explanation().layout()).isEqualTo(Layout.OUTCOME_FIRST);
        assertThat(actual.explanation().focus()).isEqualTo(Focus.PAYBACK);
        assertThat(actual.explanation().source()).isEqualTo(Source.FALLBACK);
        assertThat(actual.explanation().textEn()).isEqualTo(fixture.explanation().textEn());
    }

    @Test
    void keepsValidProviderFallbackAndHandlesUnreachableProvider() throws Exception {
        var fixture = standard();
        when(client.choose(any())).thenReturn(Optional.of(
                new ChoiceResponse(Source.FALLBACK, Layout.OUTCOME_FIRST, Focus.PAYBACK)))
                .thenReturn(Optional.empty());
        var fallback = explain(fixture.plan());
        assertThat(fallback.explanation().source()).isEqualTo(Source.FALLBACK);
        assertThat(explain(fixture.plan())).isEqualTo(fallback);
        assertThat(fallback.explanation().textEn()).isEqualTo(fixture.explanation().textEn());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 299999})
    void legitimatelyEmptyPlansNeverCallPython(int budget) throws Exception {
        var plan = variant(node -> {
            node.putArray("items");
            node.put("budgetVnd", budget);
            totals(node).put("investmentVnd", 0).put("annualReductionKg", 0).put("annualSavingVnd", 0);
        });
        var actual = explain(plan);
        assertThat(actual.explanation().layout()).isEqualTo(Layout.NOTICE);
        assertThat(actual.explanation().source()).isEqualTo(Source.TEMPLATE);
        assertThat(actual.explanation().textVi()).startsWith("Chưa chọn được giải pháp");
        assertThat(actual.explanation().textVi()).doesNotContain("Không có phương án", "Vốn đầu tư", "hoàn vốn");
        verifyNoInteractions(client);
    }

    @Test
    void infeasibleIsDistinctFromAnEmptyPlanAndKeepsAnExplicitZeroCap() throws Exception {
        var plan = variant(node -> {
            node.put("status", "INFEASIBLE").put("mode", "MIN_COST").put("budgetVnd", 0);
            node.putArray("items");
            node.remove("totals");
            node.remove("macc");
        });
        var actual = explain(plan);
        assertThat(actual.explanation().layout()).isEqualTo(Layout.NOTICE);
        assertThat(actual.explanation().textEn()).contains("No plan meets", "investment cap of VND 0")
                .doesNotContain("payback", "abatement cost");
        verifyNoInteractions(client);
    }

    @ParameterizedTest
    @ValueSource(strings = {"BASELINE_UNAVAILABLE", "TARGET_REQUIRES_BASELINE", "TARGET_REQUIRED", "INVALID_PERIOD_BASIS",
            "EMPTY_CATALOG", "PLANNER_TIMEOUT", "PLANNER_UNAVAILABLE", "INVALID_PLANNER_RESPONSE"})
    void preservesPlannerErrors(String code) throws Exception {
        var plan = standard().plan();
        var input = request();
        when(planner.plan(plan.periodId(), input)).thenThrow(new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, code));
        assertCode(() -> service.explain(plan.periodId(), input), code);
        verifyNoInteractions(client);
    }

    @ParameterizedTest
    @ValueSource(strings = {"totals", "targetMet", "budgetVnd", "status"})
    void refusesStructurallyIncompletePlans(String missing) throws Exception {
        var plan = variant(node -> node.remove(missing));
        assertCode(() -> explain(plan), "INVALID_PLANNER_RESPONSE");
        verifyNoInteractions(client);
    }

    @Test
    void aFutureUnknownMeasureDoesNotBecomeAFreeTextClaim() throws Exception {
        var plan = variant(node -> {
            var item = (ObjectNode) node.withArray("items").get(0);
            item.put("code", "NEW_MEASURE").put("nameVi", "Unverified provider name");
        });
        var explanation = explain(plan).explanation();
        assertThat(explanation.source()).isEqualTo(Source.FALLBACK);
        assertThat(explanation.textVi()).contains("Xem danh sách giải pháp đã chọn").doesNotContain("Unverified", "chi phí thấp nhất");
        verifyNoInteractions(client);
    }

    private ExplainedPlan explain(PlanResponse plan) throws Exception {
        var base = request();
        var input = new PlannerDtos.PlanRequest(base.facilityId(), plan.mode(), plan.budgetVnd(), plan.basis(),
                BigDecimal.valueOf(60), base.ledCount(), base.motorCount(), base.motorKwEach(), base.oilBoilerTph(), null);
        when(planner.plan(plan.periodId(), input)).thenReturn(plan);
        return service.explain(plan.periodId(), input);
    }
}
