package com.ecotrace.reconciliation;

import com.ecotrace.ai.dto.AiDtos.ExplainReconciliationRequest;
import com.ecotrace.ai.dto.AiDtos.ExplainReconciliationResponse;
import com.ecotrace.ai.dto.AiDtos.ExplanationInput;
import com.ecotrace.ai.dto.AiDtos.ExplanationOutput;
import com.ecotrace.common.tenant.TenantContext;
import com.ecotrace.document.DocumentRepository;
import com.ecotrace.document.DocumentRepository.ExplanationDocumentView;
import com.ecotrace.document.domain.Document;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.service.OrganizationService;
import com.ecotrace.reconciliation.ExplanationDtos.DocumentReference;
import com.ecotrace.reconciliation.ExplanationDtos.ExplainedReport;
import com.ecotrace.reconciliation.ExplanationDtos.ExplanationGroup;
import com.ecotrace.reconciliation.ExplanationDtos.ExplanationItem;
import com.ecotrace.reconciliation.ExplanationDtos.Source;
import com.ecotrace.reconciliation.ExplanationEvidence.PreparedGroup;
import com.ecotrace.reconciliation.ExplanationEvidence.PreparedItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Service
public class ReconciliationExplanationService {
    private static final Logger log = LoggerFactory.getLogger(ReconciliationExplanationService.class);
    private static final Pattern TOKENS = Pattern.compile("[0-9]{4}-[0-9]{2}|-?[0-9]+(?:[.,][0-9]+)?");
    private static final Pattern UNSAFE_TEXT = Pattern.compile("[<>\\[\\]{}`*_#\\\\\\p{Cc}\\p{Cf}]");
    private static final Map<String, String> SKIPPED_ACTIONS = Map.of(
            "MASS_BALANCE", "INPUT_MASS", "ENERGY_INTENSITY", "INPUT_ENERGY",
            "SHIPMENT_MATCH", "INPUT_SHIPMENT", "PERIOD_CONTINUITY", "INPUT_PERIOD");

    private final OrganizationService organizations;
    private final ReconciliationService reconciliation;
    private final DocumentRepository documents;
    private final ReconciliationExplanationClient client;

    public ReconciliationExplanationService(OrganizationService organizations, ReconciliationService reconciliation,
                                            DocumentRepository documents, ReconciliationExplanationClient client) {
        this.organizations = organizations;
        this.reconciliation = reconciliation;
        this.documents = documents;
        this.client = client;
    }

    public ExplainedReport explain(UUID periodId) {
        UUID orgId = TenantContext.organizationId();
        ReportingPeriod period = organizations.requirePeriod(periodId);
        ReconciliationReport report = reconciliation.run(orgId, period);
        return explainReport(orgId, period, report);
    }

    private ExplainedReport explainReport(UUID orgId, ReportingPeriod period, ReconciliationReport report) {
        long started = System.nanoTime();
        List<PreparedGroup> prepared = ExplanationEvidence.prepare(report);
        Map<UUID, ExplanationDocumentView> files;
        String outcome = "OK";
        try {
            files = findFiles(orgId, period, prepared);
        } catch (DataAccessException e) {
            files = Map.of();
            outcome = "DOCUMENT_LOOKUP_FAILED";
        }

        Map<String, List<DocumentReference>> references = new HashMap<>();
        List<ExplanationInput> inputs = new ArrayList<>();
        for (PreparedGroup group : prepared) {
            for (PreparedItem item : group.items()) {
                var verified = ExplanationEvidence.verifyDocuments(group.check().code(), item, files);
                references.put(item.key(), verified);
                if (item.available()) inputs.add(item.input(group.check(), verified));
            }
        }

        Map<String, ExplanationOutput> outputs = Map.of();
        if (!inputs.isEmpty() && "OK".equals(outcome)) {
            var response = client.explain(new ExplainReconciliationRequest(List.copyOf(inputs)));
            outputs = matchOutputKeys(inputs, response);
            if (outputs.isEmpty()) outcome = "EXPLANATIONS_UNAVAILABLE";
        }
        List<ExplanationGroup> groups = renderGroups(prepared, references, outputs);
        if ("OK".equals(outcome) && groups.stream().flatMap(group -> group.items().stream())
                .anyMatch(item -> item.source() == Source.BACKEND)) {
            outcome = "PARTIAL_FALLBACK";
        }
        logOutcome(started, groups, outcome);
        return new ExplainedReport(report, groups);
    }

    private Map<UUID, ExplanationDocumentView> findFiles(UUID orgId, ReportingPeriod period, List<PreparedGroup> groups) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (PreparedGroup group : groups) {
            for (PreparedItem item : group.items()) {
                item.documents().forEach(reference -> ids.add(reference.id()));
            }
        }
        if (ids.isEmpty()) return Map.of();
        Map<UUID, ExplanationDocumentView> files = new HashMap<>();
        for (var row : documents.findExplanationDocuments(
                orgId, period.getId(), period.getFacilityId(), Document.Status.ENTERED, ids)) {
            files.put(row.getId(), row);
        }
        return files;
    }

    private static Map<String, ExplanationOutput> matchOutputKeys(
            List<ExplanationInput> inputs, Optional<ExplainReconciliationResponse> result) {
        Set<String> keys = new LinkedHashSet<>();
        inputs.forEach(input -> keys.add(input.key()));
        List<ExplanationOutput> items = result.map(ExplainReconciliationResponse::items).orElse(List.of());
        if (items.size() != keys.size()) return Map.of();
        Map<String, ExplanationOutput> outputs = new HashMap<>();
        for (ExplanationOutput item : items) {
            if (item == null || !keys.contains(item.key()) || outputs.putIfAbsent(item.key(), item) != null) {
                return Map.of();
            }
        }
        return outputs;
    }

    private static List<ExplanationGroup> renderGroups(
            List<PreparedGroup> groups, Map<String, List<DocumentReference>> references,
            Map<String, ExplanationOutput> outputs) {
        return groups.stream().map(group -> {
            var items = group.items().stream().map(item -> render(
                    group.check(), item, references.get(item.key()), outputs.get(item.key()))).toList();
            return new ExplanationGroup(group.check().code(), group.check().status(), group.totalCases(), items);
        }).toList();
    }

    private static ExplanationItem render(CheckResult check, PreparedItem item, List<DocumentReference> references,
                                          ExplanationOutput output) {
        var input = item.input(check, references);
        Source source = validatedSource(input, output);
        if (source == Source.BACKEND) {
            return new ExplanationItem(item.key(), item.reason(), source, check.message(), check.messageEn(),
                    null, null, references);
        }
        return new ExplanationItem(item.key(), item.reason(), source, output.textVi(), output.textEn(),
                output.nextVi(), output.nextEn(), references);
    }

    private static Source validatedSource(ExplanationInput input, ExplanationOutput output) {
        if (output == null || !input.code().equals(output.code()) || !input.status().equals(output.status())
                || !input.reason().equals(output.reason()) || !input.documentIds().equals(output.documentIds())) {
            return Source.BACKEND;
        }
        List<String> options = actions(input);
        boolean template = "TEMPLATE".equals(output.source()) && !options.isEmpty()
                && options.getFirst().equals(output.action());
        boolean gemini = "GEMINI".equals(output.source()) && options.size() == 2
                && output.action() != null && options.contains(output.action());
        if ((!template && !gemini) || !validText(input, output)) return Source.BACKEND;
        return template ? Source.TEMPLATE : Source.GEMINI;
    }

    private static List<String> actions(ExplanationInput input) {
        return switch (input.reason()) {
            case "MASS" -> "PASSED".equals(input.status()) ? List.of("DONE") : List.of("CHECK_MATERIAL", "CHECK_OUTPUT");
            case "ENERGY" -> "PASSED".equals(input.status()) ? List.of("DONE") : List.of("CHECK_ELECTRICITY", "CHECK_OUTPUT");
            case "CONTEXT_MATCH", "NUMERIC_MATCH", "CONTINUOUS" -> List.of("DONE");
            case "NO_ELIGIBLE_CANDIDATE" -> List.of("CHECK_WEIGHT_DATE", "CHECK_MATERIAL");
            case "ALREADY_USED" -> List.of("CHECK_ALLOCATION", "CHECK_WEIGHT_DATE");
            case "TOO_MANY_CANDIDATES" -> List.of("CHECK_WEIGHT_DATE", "COMPARE_PARTIES");
            case "EVIDENCE_UNAVAILABLE" -> List.of("RETRY_COMPARE", "COMPARE_PARTIES");
            case "CONFLICTING_EVIDENCE", "AMBIGUOUS" -> List.of("COMPARE_PARTIES", "CHECK_CARGO");
            case "MONTH_REVIEW" -> monthActions(input.facts());
            case "DUPLICATES" -> List.of("CHECK_DUPLICATES", "CHECK_SOURCE");
            case "SKIPPED" -> List.of(SKIPPED_ACTIONS.get(input.code()));
            default -> List.of();
        };
    }

    private static List<String> monthActions(Map<String, String> facts) {
        if (facts.get("missing").isEmpty()) return List.of("CHECK_METERS");
        if (facts.get("multiple").isEmpty()) return List.of("CHECK_MISSING");
        return List.of("CHECK_MISSING", "CHECK_METERS");
    }

    private static boolean validText(ExplanationInput input, ExplanationOutput output) {
        return safeLine(output.textVi(), 400) && valuesInOrder(output.textVi(), expectedNumbers(input, true))
                && safeLine(output.textEn(), 400) && valuesInOrder(output.textEn(), expectedNumbers(input, false))
                && safeLine(output.nextVi(), 240) && valuesInOrder(output.nextVi(), List.of())
                && safeLine(output.nextEn(), 240) && valuesInOrder(output.nextEn(), List.of());
    }

    private static boolean safeLine(String text, int limit) {
        if (text == null || text.isBlank() || !text.equals(text.strip())
                || text.codePointCount(0, text.length()) > limit || UNSAFE_TEXT.matcher(text).find()) {
            return false;
        }
        // The energy unit is the only use of a slash in the rendered explanations.
        String plain = text.replace("kWh/tấn", "").replace("kWh/t", "").toLowerCase(Locale.ROOT);
        return !plain.contains("/") && !plain.contains("www.") && !plain.contains("mailto:");
    }

    private static List<String> expectedNumbers(ExplanationInput input, boolean vietnamese) {
        Map<String, String> facts = input.facts();
        List<String> expected = new ArrayList<>();
        var fields = switch (input.reason()) {
            case "MASS" -> List.of("actual_kg", "expected_kg", "deviation_pct");
            case "ENERGY" -> List.of("actual_kwh_t", "norm_min", "norm_max");
            case "NUMERIC_MATCH", "CONTEXT_MATCH" -> List.of("weight_deviation_pct", "days_apart");
            case "CONTINUOUS" -> List.of("months_checked");
            case "DUPLICATES" -> List.of("duplicate_groups");
            default -> List.<String>of();
        };
        for (String field : fields) {
            String value = new BigDecimal(facts.get(field)).stripTrailingZeros().toPlainString();
            expected.add(vietnamese ? value.replace('.', ',') : value);
        }
        if ("DUPLICATES".equals(input.reason()) || "MONTH_REVIEW".equals(input.reason())) {
            for (String field : List.of("missing", "multiple")) {
                if (!facts.get(field).isEmpty()) expected.addAll(List.of(facts.get(field).split(", ")));
            }
        }
        return expected;
    }

    private static boolean valuesInOrder(String text, List<String> expected) {
        return TOKENS.matcher(text).results().map(match -> match.group()).toList().equals(expected);
    }

    private static void logOutcome(long start, List<ExplanationGroup> groups, String outcome) {
        var all = groups.stream().flatMap(group -> group.items().stream()).toList();
        long templates = all.stream().filter(item -> item.source() == Source.TEMPLATE).count();
        long gemini = all.stream().filter(item -> item.source() == Source.GEMINI).count();
        log.info("B7 reconciliation outcome={} templates={} gemini={} backend={} duration_ms={}",
                outcome, templates, gemini, all.size() - templates - gemini,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
    }
}
