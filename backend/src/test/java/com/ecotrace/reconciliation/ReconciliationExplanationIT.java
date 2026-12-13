package com.ecotrace.reconciliation;

import com.ecotrace.ai.AiServiceClient;
import com.ecotrace.auth.AuthController;
import com.ecotrace.auth.JwtService;
import com.ecotrace.auth.dto.AuthDtos.RegisterRequest;
import com.ecotrace.document.DocumentRepository;
import com.ecotrace.document.domain.Document;
import com.ecotrace.organization.domain.Role;
import com.ecotrace.organization.repository.AppUserRepository;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class ReconciliationExplanationIT extends PostgresIntegrationTestSupport {
    @Autowired MockMvc mvc;
    @Autowired AuthController auth;
    @Autowired ObjectMapper mapper;
    @Autowired DocumentRepository documents;
    @Autowired AppUserRepository users;
    @Autowired JwtService jwt;
    @Autowired JdbcTemplate sql;
    @MockitoBean ReconciliationExplanationClient explanation;
    @MockitoBean AiServiceClient otherAi;

    @Test
    void authenticationAndParameterChecksPrecedeTheExplanation() throws Exception {
        var owner = register();
        var other = register();
        var facility = facility(owner);
        var period = period(owner, facility, "2026-03");
        mvc.perform(post("/reconciliation/explain?periodId=" + period)).andExpect(status().isUnauthorized());
        mvc.perform(post("/reconciliation/explain").header("Authorization", owner.header())).andExpect(status().isBadRequest());
        mvc.perform(post("/reconciliation/explain?periodId=nonsense").header("Authorization", owner.header()))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/reconciliation/explain?periodId=" + period + "&key=other").header("Authorization", owner.header()))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/reconciliation/explain?periodId=" + period + "&periodId=" + period).header("Authorization", owner.header()))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/reconciliation/explain?periodId=" + period).header("Authorization", owner.header())
                .contentType("application/json").content("{}")).andExpect(status().isBadRequest());
        run(other.header(), period).andExpect(status().isNotFound());
        run(owner.header(), UUID.randomUUID()).andExpect(status().isNotFound());
        verifyNoInteractions(explanation);
    }

    @Test
    void lockedPeriodAndViewerWorkWhileTheBackendReportStaysReadOnly() throws Exception {
        var owner = register();
        var period = period(owner, facility(owner), "2026-03");
        var productId = create("/products", owner, "{\"name\":\"B7 cotton\",\"unit\":\"kg\"}");
        mvc.perform(post("/periods/" + period + "/lock").header("Authorization", owner.header())).andExpect(status().isOk());

        var viewer = users.findById(owner.user()).orElseThrow();
        viewer.setRole(Role.VIEWER);
        users.saveAndFlush(viewer);
        String authorization = "Bearer " + jwt.createAccessToken(viewer);
        List<Long> counts = counts();
        var mainReport = json(mvc.perform(get("/reconciliation?periodId=" + period).header("Authorization", authorization))
                .andExpect(status().isOk()));
        mvc.perform(get("/periods/" + period + "/passports/readiness?productId=" + productId)
                .header("Authorization", authorization)).andExpect(status().isOk());
        verify(otherAi).passportReadiness(any());
        verifyNoInteractions(explanation);

        when(explanation.explain(any())).thenReturn(Optional.empty());
        var payload = json(run(authorization, period).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store")));
        assertThat(withoutTime(payload.get("report"))).isEqualTo(withoutTime(mainReport));
        assertThat(payload.get("explanations")).hasSize(4);
        for (var group : payload.get("explanations")) {
            assertThat(group.get("status").asText()).isEqualTo("SKIPPED");
            assertThat(group.at("/items/0/source").asText()).isEqualTo("BACKEND");
        }
        verify(explanation).explain(any());
        assertThat(counts()).isEqualTo(counts);
    }

    @Test
    void documentProjectionExcludesOtherTenantsPeriodsFacilitiesAndUnenteredFiles() throws Exception {
        var owner = register();
        var other = register();
        var fac = facility(owner);
        var otherFac = facility(owner);
        var period = period(owner, fac, "2026-03");
        var otherPeriod = period(owner, fac, "2026-04");
        var differentFacilityPeriod = period(owner, otherFac, "2026-03");
        var foreignFacility = facility(other);
        var foreignPeriod = period(other, foreignFacility, "2026-03");
        var correct = doc(owner, fac, period, Document.Status.ENTERED, Document.DocType.MATERIAL_INVOICE);
        var wrongPeriod = doc(owner, fac, otherPeriod, Document.Status.ENTERED, Document.DocType.MATERIAL_INVOICE);
        var wrongFacility = doc(owner, otherFac, differentFacilityPeriod, Document.Status.ENTERED, Document.DocType.MATERIAL_INVOICE);
        var foreign = doc(other, foreignFacility, foreignPeriod, Document.Status.ENTERED, Document.DocType.MATERIAL_INVOICE);
        var pending = doc(owner, fac, period, Document.Status.PENDING_ENTRY, Document.DocType.MATERIAL_INVOICE);
        var rejected = doc(owner, fac, period, Document.Status.REJECTED, Document.DocType.MATERIAL_INVOICE);
        var allowed = documents.findExplanationDocuments(owner.org(), period, fac, Document.Status.ENTERED,
                List.of(correct, wrongPeriod, wrongFacility, foreign, pending, rejected, UUID.randomUUID()));
        assertThat(allowed).extracting(DocumentRepository.ExplanationDocumentView::getId).containsExactly(correct);
        assertThat(documents.findExplanationDocuments(owner.org(), differentFacilityPeriod, fac, Document.Status.ENTERED,
                List.of(wrongFacility))).isEmpty();
    }

    private UUID doc(Session user, UUID facility, UUID period, Document.Status status, Document.DocType type) {
        var id = UUID.randomUUID().toString();
        var doc = new Document(user.org(), facility, period, type, "b7/" + id, "Fixture.png", "image/png", 1,
                id.replace("-", "") + id.replace("-", ""), user.user());
        if (status == Document.Status.ENTERED) doc.markEntered(user.user());
        if (status == Document.Status.REJECTED) doc.reject("Dữ liệu thử");
        return documents.saveAndFlush(doc).getId();
    }

    private List<Long> counts() {
        return List.of("activity_data", "document", "reporting_period", "passport").stream()
                .map(name -> sql.queryForObject("select count(*) from " + name, Long.class)).toList();
    }

    private UUID facility(Session session) throws Exception {
        return create("/facilities", session, "{\"name\":\"B7\",\"country\":\"VN\",\"gridRegion\":\"VN\"}");
    }

    private UUID period(Session session, UUID facility, String month) throws Exception {
        var from = java.time.YearMonth.parse(month);
        return create("/periods", session, mapper.writeValueAsString(java.util.Map.of(
                "facilityId", facility, "name", month, "startDate", from.atDay(1), "endDate", from.atEndOfMonth())));
    }

    private UUID create(String path, Session session, String body) throws Exception {
        return UUID.fromString(json(mvc.perform(post(path).header("Authorization", session.header())
                .contentType("application/json").content(body)).andExpect(status().isCreated())).get("id").asText());
    }

    private ResultActions run(String header, UUID period) throws Exception {
        return mvc.perform(post("/reconciliation/explain?periodId=" + period).header("Authorization", header));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }

    private JsonNode withoutTime(JsonNode node) {
        ObjectNode copy = node.deepCopy();
        copy.remove("checkedAt");
        return copy;
    }

    private Session register() {
        var key = UUID.randomUUID();
        var session = auth.register(new RegisterRequest("B7 test " + key, null, "Hoang",
                "b7-" + key + "@example.test", "B7test!2026"));
        return new Session(UUID.fromString(session.user().id()), UUID.fromString(session.user().organizationId()),
                "Bearer " + session.accessToken());
    }

    private record Session(UUID user, UUID org, String header) {}
}
