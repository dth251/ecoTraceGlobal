package com.ecotrace.optimizer.plan;

import com.ecotrace.auth.AuthPrincipal;
import com.ecotrace.auth.JwtAuthFilter;
import com.ecotrace.auth.JwtService;
import com.ecotrace.config.SecurityConfig;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ChoiceResponse;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ExplainedPlan;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Focus;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Layout;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Source;
import com.ecotrace.optimizer.plan.PlannerDtos.Basis;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccBar;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccCurve;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccStatus;
import com.ecotrace.optimizer.plan.PlannerDtos.Mode;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanResponse;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanTotals;
import com.ecotrace.optimizer.plan.PlannerDtos.Status;
import com.ecotrace.organization.domain.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static java.math.BigDecimal.ZERO;
import static com.ecotrace.optimizer.plan.PlannerInputsTest.FACILITY;
import static com.ecotrace.optimizer.plan.PlannerInputsTest.PERIOD;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.core.context.SecurityContextHolder.clearContext;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PlannerController.class)
@Import({SecurityConfig.class, JwtAuthFilter.class})
class PlannerControllerTest {
    private static final String PATH = "/periods/" + PERIOD + "/optimizer/plan";
    private static final String EXPLAIN_PATH = PATH + "/explanation";
    private static final String VALID_BODY = """
            {"facilityId":"%s","mode":"MAX_REDUCTION","budgetVnd":0,"basis":"EQUIPMENT_ONLY",
             "ledCount":1,"motorCount":0,"motorKwEach":0,"oilBoilerTph":0}
            """.formatted(FACILITY);

    @Autowired MockMvc mvc;
    @MockitoBean PlannerService planner;
    @MockitoBean PlanExplanationService explanations;
    @MockitoBean JwtService jwt;

    @BeforeEach
    void authResponses() {
        clearContext();
        for (var role : Role.values()) {
            when(jwt.parseAccessToken(role.name())).thenReturn(new AuthPrincipal(
                    UUID.randomUUID(), UUID.randomUUID(), "d3@example.com", role));
        }
    }

    @Test
    void endpointRequiresAuthentication() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(planner);
    }

    @ParameterizedTest
    @ValueSource(strings = {"VIEWER", "SYSTEM_ADMIN"})
    void endpointRejectsReadOnlyAndAdminRoles(String role) throws Exception {
        mvc.perform(post(PATH).header("Authorization", "Bearer " + role)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(planner);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OWNER", "EDITOR"})
    void endpointPermitsOwnersAndEditors(String role) throws Exception {
        var totals = new PlanTotals(ZERO, ZERO, ZERO, ZERO, ZERO, null, null, null);
        when(planner.plan(eq(PERIOD), any())).thenReturn(new PlanResponse(PERIOD, FACILITY,
                Mode.MAX_REDUCTION, Basis.EQUIPMENT_ONLY, Status.OPTIMAL, BigDecimal.ZERO,
                null, null, null, null, null, null, null, false, List.of(), List.of(), totals,
                new MaccCurve(MaccStatus.READY, List.of(), ZERO)));
        mvc.perform(post(PATH).header("Authorization", "Bearer " + role)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.budgetVnd").value(0))
                .andExpect(jsonPath("$.baselineKg").doesNotExist())
                .andExpect(jsonPath("$.macc.bars").isEmpty())
                .andExpect(jsonPath("$.macc.totalReductionTonnes").value(0))
                .andExpect(jsonPath("$.macc.totalReductionTonnes").isNumber());
    }

    @Test
    void writesSignedCostAsNumberAndOmitsAbsentPayback() throws Exception {
        var bar = new MaccBar("LED_LIGHTING", 10, BigDecimal.ONE, ZERO, BigDecimal.ONE,
                new BigDecimal("-12"), null);
        var totals = new PlanTotals(ZERO, ZERO, ZERO, new BigDecimal("1000"), ZERO, null, null, null);
        when(planner.plan(eq(PERIOD), any())).thenReturn(new PlanResponse(PERIOD, FACILITY,
                Mode.MAX_REDUCTION, Basis.EQUIPMENT_ONLY, Status.OPTIMAL, ZERO,
                null, null, null, null, null, null, null, false, List.of(), List.of(), totals,
                new MaccCurve(MaccStatus.READY, List.of(bar), BigDecimal.ONE)));

        mvc.perform(post(PATH).header("Authorization", "Bearer OWNER")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.macc.bars[0].costPerTonneCo2eVnd").value(-12))
                .andExpect(jsonPath("$.macc.bars[0].costPerTonneCo2eVnd").isNumber())
                .andExpect(jsonPath("$.macc.bars[0].simplePaybackYears").doesNotHaveJsonPath());
    }

    @Test
    void omitsMaccAndTotalsForInfeasibleTarget() throws Exception {
        when(planner.plan(eq(PERIOD), any())).thenReturn(new PlanResponse(PERIOD, FACILITY,
                Mode.MIN_COST, Basis.INVENTORY, Status.INFEASIBLE, ZERO,
                null, BigDecimal.TEN, null, BigDecimal.TEN, BigDecimal.ONE, null, false,
                false, List.of(), List.of(), null, null));

        mvc.perform(post(PATH).header("Authorization", "Bearer OWNER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("MAX_REDUCTION", "MIN_COST").replace("EQUIPMENT_ONLY", "INVENTORY")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetMet").value(false))
                .andExpect(jsonPath("$.totals").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.macc").doesNotHaveJsonPath());
    }

    @Test
    void keepsPlanTotalsWhenMaccIsOutOfRange() throws Exception {
        var totals = new PlanTotals(ZERO, ZERO, ZERO, new BigDecimal("1000"), ZERO, null, null, null);
        when(planner.plan(eq(PERIOD), any())).thenReturn(new PlanResponse(PERIOD, FACILITY,
                Mode.MAX_REDUCTION, Basis.EQUIPMENT_ONLY, Status.OPTIMAL, ZERO,
                null, null, null, null, null, null, null, false, List.of(), List.of(), totals,
                new MaccCurve(MaccStatus.OUT_OF_RANGE, List.of(), null)));

        mvc.perform(post(PATH).header("Authorization", "Bearer OWNER")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.annualReductionKg").value(1000))
                .andExpect(jsonPath("$.macc.status").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.macc.bars").isEmpty())
                .andExpect(jsonPath("$.macc.totalReductionTonnes").doesNotHaveJsonPath());
    }

    @Test
    void validatesUnknownFieldsWrongTypesAndCrossFieldRules() throws Exception {
        for (String body : List.of(
                VALID_BODY.replace(FACILITY.toString(), "abc"),
                VALID_BODY.replace("\"ledCount\":1", "\"ledCount\":1.5"),
                VALID_BODY.replace("\"ledCount\":1", "\"ledCount\":true"),
                VALID_BODY.replace("\"mode\":\"MAX_REDUCTION\"", "\"mode\":0"),
                VALID_BODY.replace("\"budgetVnd\":0", "\"budgetVnd\":\"100\""),
                VALID_BODY.replace("\"budgetVnd\":0", "\"budgetVnd\":null"),
                VALID_BODY.replace("\"budgetVnd\":0", "\"budgetVnd\":0.1"),
                VALID_BODY.replace("\"budgetVnd\":0", "\"budgetVnd\":10000000000001"),
                VALID_BODY.replace("\"budgetVnd\":0", "\"budgetVnd\":0,\"capex\":99"),
                VALID_BODY.replace("\"budgetVnd\":0", "\"budgetVnd\":0,\"macc\":{}"),
                VALID_BODY.replace("\"budgetVnd\":0", "\"budgetVnd\":0,\"targetReductionPct\":10"),
                VALID_BODY.replace("\"motorKwEach\":0", "\"motorKwEach\":10"),
                VALID_BODY.replace("\"oilBoilerTph\":0", "\"oilBoilerTph\":0.11"),
                "null", "{} {}", "")) {
            mvc.perform(post(PATH).header("Authorization", "Bearer OWNER")
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.details[0].field").exists());
        }
        verifyNoInteractions(planner);
    }

    @Test
    void explanationRequiresAuthentication() throws Exception {
        mvc.perform(post(EXPLAIN_PATH).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(explanations);
    }

    @ParameterizedTest
    @ValueSource(strings = {"VIEWER", "SYSTEM_ADMIN"})
    void explanationRejectsReadOnlyAndAdminRoles(String role) throws Exception {
        mvc.perform(post(EXPLAIN_PATH).header("Authorization", "Bearer " + role)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(explanations);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OWNER", "EDITOR"})
    void returnsSamePlanAndExplanationWithoutCaching(String role) throws Exception {
        var plan = new PlanResponse(PERIOD, FACILITY, Mode.MAX_REDUCTION, Basis.EQUIPMENT_ONLY, Status.OPTIMAL,
                ZERO, null, null, null, null, null, null, null, false, List.of(), List.of(),
                new PlanTotals(ZERO, ZERO, ZERO, ZERO, ZERO, null, null, null),
                new MaccCurve(MaccStatus.READY, List.of(), ZERO));
        when(explanations.explain(eq(PERIOD), any())).thenReturn(new ExplainedPlan(plan,
                PlanExplanationRenderer.render(plan, new ChoiceResponse(Source.TEMPLATE, Layout.NOTICE, Focus.NONE))));
        mvc.perform(post(EXPLAIN_PATH).header("Authorization", "Bearer " + role)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.plan.periodId").value(PERIOD.toString()))
                .andExpect(jsonPath("$.plan.macc.bars").isEmpty())
                .andExpect(jsonPath("$.explanation.layout").value("NOTICE"))
                .andExpect(jsonPath("$.explanation.source").value("TEMPLATE"))
                .andExpect(jsonPath("$.explanation.textVi").isString())
                .andExpect(jsonPath("$.explanation.textEn").isString());
        verify(explanations).explain(eq(PERIOD), any());
        verifyNoInteractions(planner);
    }

    @Test
    void explanationAppliesTheSameStrictParserBeforeCallingService() throws Exception {
        for (String body : List.of(
                VALID_BODY.replace("\"ledCount\":1", "\"ledCount\":1,\"plan\":{}"),
                VALID_BODY.replace("\"ledCount\":1", "\"ledCount\":1,\"ledCount\":1"),
                VALID_BODY.replace("\"ledCount\":1", "\"ledCount\":1.0"),
                VALID_BODY.replace("MAX_REDUCTION", "SUM_COST"),
                VALID_BODY.replace("\"budgetVnd\":0", "\"budgetVnd\":\"0\""),
                VALID_BODY + "{}", "{} {}", "", "null")) {
            mvc.perform(post(EXPLAIN_PATH).header("Authorization", "Bearer OWNER")
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.details[0].field").exists());
        }
        verifyNoInteractions(planner, explanations);
    }
}
