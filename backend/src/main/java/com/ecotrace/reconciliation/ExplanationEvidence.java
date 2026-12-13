package com.ecotrace.reconciliation;

import com.ecotrace.ai.dto.AiDtos.ExplanationInput;
import com.ecotrace.document.DocumentRepository.ExplanationDocumentView;
import com.ecotrace.document.domain.Document.DocType;
import com.ecotrace.reconciliation.ExplanationDtos.DocumentReference;
import com.ecotrace.reconciliation.ExplanationDtos.Role;
import com.ecotrace.reconciliation.check.EnergyIntensityCheck;
import com.ecotrace.reconciliation.check.MassBalanceCheck;
import com.ecotrace.reconciliation.check.PeriodContinuityCheck;
import com.ecotrace.reconciliation.check.ShipmentMatchCheck;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Projects the facts and document references already supplied by the reconciliation checks. */
final class ExplanationEvidence {
    static final String UNAVAILABLE = "UNAVAILABLE";

    private static final Set<String> SUPPORTED = Set.of(
            MassBalanceCheck.CODE, EnergyIntensityCheck.CODE, ShipmentMatchCheck.CODE, PeriodContinuityCheck.CODE);
    private static final Pattern DECIMAL = Pattern.compile("-?(0|[1-9][0-9]{0,19})(\\.[0-9]{1,12})?");
    private static final Pattern COUNT = Pattern.compile("0|[1-9][0-9]{0,9}");
    private static final Pattern MONTH = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");
    private static final Pattern UUID_TEXT = Pattern.compile("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    private static final Pattern FILE_CONTROLS = Pattern.compile("[\\p{Cc}\\x{061C}\\x{200E}\\x{200F}\\x{202A}-\\x{202E}\\x{2066}-\\x{206F}]");
    private static final int MAX_SHIPMENT_ITEMS = 5;
    private static final int MAX_REFERENCES = 6;
    private static final int MAX_CANDIDATES = 32;

    private ExplanationEvidence() {}

    record ReferenceCandidate(UUID id, Role role) {}

    record PreparedGroup(CheckResult check, int totalCases, List<PreparedItem> items) {}

    record PreparedItem(String key, String reason, Map<String, String> facts, List<ReferenceCandidate> documents) {
        boolean available() {
            return !UNAVAILABLE.equals(reason);
        }

        ExplanationInput input(CheckResult check, List<DocumentReference> verifiedDocuments) {
            return new ExplanationInput(key, check.code(), check.status().name(), reason, facts,
                    verifiedDocuments.stream().map(DocumentReference::id).toList());
        }
    }

    static List<PreparedGroup> prepare(ReconciliationReport report) {
        Set<String> seen = new HashSet<>();
        Set<String> repeated = new HashSet<>();
        for (CheckResult check : report.checks()) {
            if (!seen.add(check.code())) repeated.add(check.code());
        }
        return report.checks().stream()
                .filter(check -> check.code() != null && SUPPORTED.contains(check.code()) && !repeated.contains(check.code()))
                .map(ExplanationEvidence::prepareGroup)
                .toList();
    }

    private static PreparedGroup prepareGroup(CheckResult check) {
        try {
            require(check.status() != null);
            if (check.status() == CheckStatus.SKIPPED) {
                return single(check, item(check, 0, "SKIPPED", Map.of(), List.of()));
            }
            require(check.details() != null);
            return switch (check.code()) {
                case MassBalanceCheck.CODE -> single(check, mass(check));
                case EnergyIntensityCheck.CODE -> single(check, energy(check));
                case ShipmentMatchCheck.CODE -> shipments(check);
                case PeriodContinuityCheck.CODE -> single(check, continuity(check));
                default -> throw new InvalidEvidence();
            };
        } catch (InvalidEvidence e) {
            return single(check, item(check, 0, UNAVAILABLE, Map.of(), List.of()));
        }
    }

    private static PreparedGroup single(CheckResult check, PreparedItem item) {
        return new PreparedGroup(check, 1, List.of(item));
    }

    private static PreparedItem mass(CheckResult check) {
        require("kg".equals(check.unit()));
        return item(check, 0, "MASS", Map.of(
                "actual_kg", decimal(check.actual(), false),
                "expected_kg", decimal(check.expected(), false),
                "deviation_pct", decimal(check.details().get("deviationPct"), true)), related(check));
    }

    private static PreparedItem energy(CheckResult check) {
        require("kWh/t".equals(check.unit()));
        String min = decimal(check.details().get("normMin"), false);
        String max = decimal(check.details().get("normMax"), false);
        require(new BigDecimal(min).compareTo(new BigDecimal(max)) <= 0);
        return item(check, 0, "ENERGY", Map.of(
                "actual_kwh_t", decimal(check.actual(), false),
                "norm_min", min, "norm_max", max), related(check));
    }

    private static PreparedItem continuity(CheckResult check) {
        Map<String, Object> details = check.details();
        List<String> missing = months(details.get("missingElectricityMonths"));
        List<String> multiple = months(details.get("monthsWithSeveralElectricityBills"));
        List<?> duplicates = list(details.get("duplicateGroups"));
        for (Object group : duplicates) {
            require(list(group).stream().allMatch(id -> uuid(id) != null));
        }
        boolean needsReview = !missing.isEmpty() || !multiple.isEmpty();
        String reason = switch (check.status()) {
            case PASSED -> {
                require(duplicates.isEmpty() && !needsReview);
                yield "CONTINUOUS";
            }
            case WARNING -> {
                require(duplicates.isEmpty() && needsReview);
                yield "MONTH_REVIEW";
            }
            case FAILED -> {
                require(!duplicates.isEmpty());
                yield "DUPLICATES";
            }
            default -> throw new InvalidEvidence();
        };
        return item(check, 0, reason, Map.of(
                "months_checked", count(details.get("monthsChecked")),
                "duplicate_groups", Integer.toString(duplicates.size()),
                "missing", shortMonthList(missing), "missing_count", Integer.toString(missing.size()),
                "multiple", shortMonthList(multiple), "multiple_count", Integer.toString(multiple.size())), related(check));
    }

    private static List<String> months(Object value) {
        return list(value).stream().map(entry -> {
            require(entry instanceof String text && MONTH.matcher(text).matches() && !text.startsWith("0000"));
            return (String) entry;
        }).toList();
    }

    private static String shortMonthList(List<String> months) {
        return months.stream().limit(3).collect(Collectors.joining(", "));
    }

    private static PreparedGroup shipments(CheckResult check) {
        Map<String, Object> details = check.details();
        long shipments = Long.parseLong(count(details.get("shipments")));
        long matched = Long.parseLong(count(details.get("matched")));
        long unmatched = Long.parseLong(count(details.get("unmatched")));
        count(details.get("skippedNoWeight"));
        List<?> pairs = list(details.get("pairs"));
        List<?> warnings = list(details.get("unmatchedDetails"));
        require(shipments == matched + unmatched && pairs.size() == matched && warnings.size() == unmatched);
        boolean passed = check.status() == CheckStatus.PASSED && matched > 0 && unmatched == 0;
        require(passed || (check.status() == CheckStatus.WARNING && unmatched > 0));
        List<?> visible = passed ? pairs : warnings;
        List<PreparedItem> items = new ArrayList<>(Math.min(visible.size(), MAX_SHIPMENT_ITEMS));
        for (int i = 0; i < Math.min(visible.size(), MAX_SHIPMENT_ITEMS); i++) {
            Map<?, ?> row = map(visible.get(i));
            items.add(passed ? matched(check, i, row) : unmatched(check, i, row));
        }
        return new PreparedGroup(check, visible.size(), List.copyOf(items));
    }

    private static PreparedItem matched(CheckResult check, int index, Map<?, ?> row) {
        String reason = reason(row);
        require("CONTEXT_MATCH".equals(reason) || "NUMERIC_MATCH".equals(reason));
        List<ReferenceCandidate> documents = List.of(
                reference(row.get("shipmentDocumentId"), Role.SHIPMENT),
                reference(row.get("materialDocumentId"), Role.MATCHED));
        return item(check, index, reason, Map.of(
                "weight_deviation_pct", decimal(row.get("weightDeviationPct"), false),
                "days_apart", count(row.get("daysApart"))), documents);
    }

    private static PreparedItem unmatched(CheckResult check, int index, Map<?, ?> row) {
        String reason = reason(row);
        String candidateCount = count(row.get("candidateCount"));
        long count = Long.parseLong(candidateCount);
        List<?> candidates = list(row.get("candidates"));
        require(switch (reason) {
            case "NO_ELIGIBLE_CANDIDATE" -> count == 0;
            case "AMBIGUOUS" -> count >= 2 && candidates.size() >= 2;
            case "TOO_MANY_CANDIDATES" -> count > MAX_CANDIDATES;
            case "ALREADY_USED", "CONFLICTING_EVIDENCE", "EVIDENCE_UNAVAILABLE" -> count >= 1;
            default -> false;
        });
        List<ReferenceCandidate> documents = new ArrayList<>();
        documents.add(reference(row.get("shipmentDocumentId"), Role.SHIPMENT));
        if (!"NO_ELIGIBLE_CANDIDATE".equals(reason)) {
            for (Object candidate : candidates) {
                documents.add(reference(map(candidate).get("materialDocumentId"), Role.CANDIDATE));
            }
        }
        return item(check, index, reason, Map.of("candidate_count", candidateCount), documents);
    }

    private static String reason(Map<?, ?> row) {
        if (row.get("reason") instanceof String value) return value;
        throw new InvalidEvidence();
    }

    private static List<ReferenceCandidate> related(CheckResult check) {
        if (check.documentIds() == null) return List.of();
        return check.documentIds().stream().filter(Objects::nonNull).distinct()
                .sorted(Comparator.comparing(UUID::toString)).limit(MAX_REFERENCES)
                .map(id -> new ReferenceCandidate(id, Role.RELATED)).toList();
    }

    private static ReferenceCandidate reference(Object value, Role role) {
        return new ReferenceCandidate(uuid(value), role);
    }

    private static PreparedItem item(CheckResult check, int index, String reason, Map<String, String> facts,
                                     List<ReferenceCandidate> proposed) {
        var allowed = check.documentIds() == null ? Set.<UUID>of() : new HashSet<>(check.documentIds());
        Map<UUID, ReferenceCandidate> unique = new LinkedHashMap<>();
        int candidateCount = 0;
        for (ReferenceCandidate candidate : proposed) {
            if (candidate.id() == null || !allowed.contains(candidate.id()) || unique.containsKey(candidate.id())) continue;
            if (candidate.role() == Role.CANDIDATE && candidateCount == MAX_REFERENCES - 1) break;
            unique.put(candidate.id(), candidate);
            if (candidate.role() == Role.CANDIDATE) candidateCount++;
            if (unique.size() == MAX_REFERENCES) break;
        }
        return new PreparedItem(check.code() + ":" + index, reason, facts, List.copyOf(unique.values()));
    }

    static List<DocumentReference> verifyDocuments(String code, PreparedItem item,
                                                   Map<UUID, ExplanationDocumentView> files) {
        List<DocumentReference> verified = new ArrayList<>(item.documents().size());
        for (ReferenceCandidate candidate : item.documents()) {
            ExplanationDocumentView file = files.get(candidate.id());
            if (file == null || !matchesDocumentType(code, candidate.role(), file.getDocType())) continue;
            verified.add(new DocumentReference(candidate.id(), candidate.role(), fileName(file.getFileName())));
        }
        return List.copyOf(verified);
    }

    private static boolean matchesDocumentType(String code, Role role, DocType type) {
        if (type == null) return false;
        return switch (role) {
            case SHIPMENT -> type == DocType.BILL_OF_LADING;
            case MATCHED, CANDIDATE -> type == DocType.MATERIAL_INVOICE;
            case RELATED -> switch (code) {
                case MassBalanceCheck.CODE -> type == DocType.MATERIAL_INVOICE;
                case EnergyIntensityCheck.CODE -> type == DocType.ELECTRICITY_BILL;
                case PeriodContinuityCheck.CODE -> true;
                default -> false;
            };
        };
    }

    private static String fileName(String rawName) {
        if (rawName == null) return null;
        String base = rawName.substring(Math.max(rawName.lastIndexOf('/'), rawName.lastIndexOf('\\')) + 1);
        String clean = FILE_CONTROLS.matcher(base).replaceAll("").strip();
        if (clean.isEmpty()) return null;
        int length = Math.min(120, clean.codePointCount(0, clean.length()));
        return clean.substring(0, clean.offsetByCodePoints(0, length)).stripTrailing();
    }

    static UUID uuid(Object value) {
        if (value instanceof UUID id) return id;
        if (value instanceof String text && UUID_TEXT.matcher(text).matches()) return UUID.fromString(text);
        return null;
    }

    private static BigDecimal number(Object value) {
        if (value instanceof BigDecimal decimal) return decimal;
        if (value instanceof BigInteger integer) return new BigDecimal(integer);
        if (value instanceof Integer || value instanceof Long || value instanceof Short || value instanceof Byte) {
            return BigDecimal.valueOf(((Number) value).longValue());
        }
        throw new InvalidEvidence();
    }

    private static String decimal(Object value, boolean signed) {
        BigDecimal decimal = number(value);
        require((signed || decimal.signum() >= 0) && decimal.scale() <= 12
                && (long) decimal.precision() - decimal.scale() <= 20);
        String plain = decimal.toPlainString();
        require(DECIMAL.matcher(plain).matches());
        return plain;
    }

    private static String count(Object value) {
        BigDecimal decimal = number(value).stripTrailingZeros();
        require(decimal.signum() >= 0 && decimal.scale() <= 0
                && (long) decimal.precision() - decimal.scale() <= 10);
        String plain = decimal.toPlainString();
        require(COUNT.matcher(plain).matches());
        return plain;
    }

    private static List<?> list(Object value) {
        if (value instanceof List<?> entries) return entries;
        throw new InvalidEvidence();
    }

    private static Map<?, ?> map(Object value) {
        if (value instanceof Map<?, ?> entries) return entries;
        throw new InvalidEvidence();
    }

    private static void require(boolean condition) {
        if (!condition) throw new InvalidEvidence();
    }

    private static final class InvalidEvidence extends RuntimeException {}
}
