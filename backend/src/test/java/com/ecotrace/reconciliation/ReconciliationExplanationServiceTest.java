package com.ecotrace.reconciliation;

import com.ecotrace.ai.dto.AiDtos.ExplainReconciliationResponse;
import com.ecotrace.ai.dto.AiDtos.ExplanationInput;
import com.ecotrace.ai.dto.AiDtos.ExplanationOutput;
import com.ecotrace.auth.AuthPrincipal;
import com.ecotrace.document.DocumentRepository;
import com.ecotrace.document.domain.Document;
import com.ecotrace.organization.domain.Role;
import com.ecotrace.organization.service.OrganizationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ReconciliationExplanationServiceTest {
    private final OrganizationService organizations = mock(OrganizationService.class);
    private final ReconciliationService reconciliation = mock(ReconciliationService.class);
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final ReconciliationExplanationClient client = mock(ReconciliationExplanationClient.class);
    private final ReconciliationExplanationService service =
            new ReconciliationExplanationService(organizations, reconciliation, documents, client);
    private final UUID periodId = UUID.fromString("00000000-0000-4000-8000-000000000099");
    private final ObjectMapper mapper = Jackson2ObjectMapperBuilder.json()
            .serializationInclusion(JsonInclude.Include.NON_NULL)
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();
    private final com.ecotrace.organization.domain.ReportingPeriod period = Fixtures.year2026();

    @BeforeEach
    void authenticate() {
        ReflectionTestUtils.setField(period, "id", periodId);
        var auth = new AuthPrincipal(UUID.randomUUID(), Fixtures.ORG, "b7@example.test", Role.VIEWER);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(auth, "", List.of()));
        when(organizations.requirePeriod(periodId)).thenReturn(period);
    }

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void publicFixtureMatchesOneReadAndOneExplanation() throws Exception {
        JsonNode expected = mapper.readTree(Files.readString(
                Path.of("..", "frontend", "src", "test", "fixtures", "b7-ambiguous.json")));
        var report = mapper.treeToValue(expected.get("report"), ReconciliationReport.class);
        var response = mapper.readValue(Files.readString(
                Path.of("..", "ai-service", "tests", "fixtures", "b7", "ambiguous.response.json")),
                ExplainReconciliationResponse.class);
        when(reconciliation.run(Fixtures.ORG, period)).thenReturn(report);
        when(client.explain(any())).thenReturn(Optional.of(response));
        var ids = report.checks().getFirst().documentIds();
        var projection = List.of(
                document(ids.get(1), "HD-01.png", Document.DocType.MATERIAL_INVOICE),
                document(ids.get(0), "VD-07.png", Document.DocType.BILL_OF_LADING),
                document(ids.get(2), "HD-02.png", Document.DocType.MATERIAL_INVOICE));
        when(documents.findExplanationDocuments(eq(Fixtures.ORG), eq(periodId), eq(Fixtures.FACILITY),
                eq(Document.Status.ENTERED), any())).thenReturn(projection);

        var result = service.explain(periodId);
        assertThat(result.report()).isSameAs(report);
        assertThat(mapper.readTree(mapper.writeValueAsBytes(result))).isEqualTo(expected);
        verify(reconciliation).run(Fixtures.ORG, period);
        verify(documents).findExplanationDocuments(eq(Fixtures.ORG), eq(periodId), eq(Fixtures.FACILITY),
                eq(Document.Status.ENTERED), any());
        verify(client).explain(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"number", "sign", "decimal", "status", "id", "html", "action"})
    void malformedItemFallsBackWhileSiblingSurvives(String change) {
        var skipped = CheckResult.skipped("SHIPMENT_MATCH", "Thiếu vận đơn.", "No bills.");
        var mass = new CheckResult("MASS_BALANCE", CheckStatus.WARNING, "Thông báo gốc", "Original message",
                new BigDecimal("1000"), new BigDecimal("950.5"), "kg",
                Map.of("deviationPct", new BigDecimal("-4.95")), List.of(), List.of());
        var report = ReconciliationReport.of(periodId, null, List.of(mass, skipped));
        when(reconciliation.run(Fixtures.ORG, period)).thenReturn(report);
        when(client.explain(any())).thenAnswer(call -> {
            var items = call.getArgument(0, com.ecotrace.ai.dto.AiDtos.ExplainReconciliationRequest.class).items();
            var input = items.getFirst();
            var vi = "Lượng nguyên liệu mua vào là 950,5 kg. Mức dự kiến theo sản lượng và hao hụt là 1000 kg. Độ lệch là -4,95%.";
            var en = "Purchased materials total 950.5 kg. The expected input based on output and loss is 1000 kg. The deviation is -4.95%.";
            String invalid = switch (change) {
                case "number" -> vi + " 999";
                case "sign" -> vi.replace("-4,95", "4,95");
                case "decimal" -> vi.replace("950,5", "950.5");
                case "html" -> "<b>" + vi + "</b>";
                default -> vi;
            };
            var bad = new ExplanationOutput(input.key(), input.code(), change.equals("status") ? "PASSED" : input.status(),
                    input.reason(), "TEMPLATE", change.equals("action") ? "DONE" : "CHECK_MATERIAL", invalid, en,
                    "Đối chiếu hóa đơn nguyên liệu với lượng nhập kho và tồn kho trong kỳ.",
                    "Compare material invoices with receipts and inventory for the period.",
                    change.equals("id") ? List.of(UUID.randomUUID()) : input.documentIds());
            return Optional.of(new ExplainReconciliationResponse(List.of(skipped(items.getLast()), bad)));
        });
        var explained = service.explain(periodId);
        assertThat(explained.explanations().getFirst().items().getFirst().source()).isEqualTo(ExplanationDtos.Source.BACKEND);
        assertThat(explained.explanations().getLast().items().getFirst().source()).isEqualTo(ExplanationDtos.Source.TEMPLATE);
        assertThat(explained.report()).isSameAs(report);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void incompleteOrDuplicateBatchUsesOriginalReport(boolean duplicate) {
        var report = ReconciliationReport.of(periodId, null, List.of(
                CheckResult.skipped("SHIPMENT_MATCH", "Thiếu vận đơn.", "No bills."),
                CheckResult.skipped("MASS_BALANCE", "Thiếu dữ liệu.", "Missing data.")));
        when(reconciliation.run(Fixtures.ORG, period)).thenReturn(report);
        when(client.explain(any())).thenAnswer(call -> {
            var input = call.getArgument(0, com.ecotrace.ai.dto.AiDtos.ExplainReconciliationRequest.class).items().getFirst();
            var one = skipped(input);
            return Optional.of(new ExplainReconciliationResponse(duplicate ? List.of(one, one) : List.of(one)));
        });
        var result = service.explain(periodId);
        assertThat(result.report()).isSameAs(report);
        assertThat(result.explanations()).allSatisfy(group ->
                assertThat(group.items().getFirst().source()).isEqualTo(ExplanationDtos.Source.BACKEND));
    }

    @Test
    void anomalyAloneNeedsNoExplanation() {
        var report = ReconciliationReport.of(periodId, null,
                List.of(CheckResult.skipped("ANOMALY_DETECTION", "Chưa có dữ liệu.", "Missing data.")));
        when(reconciliation.run(Fixtures.ORG, period)).thenReturn(report);
        assertThat(service.explain(periodId).explanations()).isEmpty();
        verifyNoInteractions(documents, client);
    }

    private static ExplanationOutput skipped(ExplanationInput input) {
        return new ExplanationOutput(input.key(), input.code(), input.status(), input.reason(), "TEMPLATE",
                "INPUT_SHIPMENT", "Chưa đủ dữ liệu để kết luận.",
                "There is insufficient information to reach a conclusion for this check.",
                "Kiểm tra vận đơn đầu vào và trường khối lượng hàng.",
                "Review inbound bills of lading and their cargo weights.", input.documentIds());
    }

    private static DocumentRepository.ExplanationDocumentView document(UUID id, String name, Document.DocType type) {
        var view = mock(DocumentRepository.ExplanationDocumentView.class);
        when(view.getId()).thenReturn(id);
        when(view.getFileName()).thenReturn(name);
        when(view.getDocType()).thenReturn(type);
        return view;
    }

}
