package com.ecotrace.reconciliation.check;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.ai.dto.AiDtos.*;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.reconciliation.CheckResult;
import com.ecotrace.reconciliation.CheckStatus;
import com.ecotrace.reconciliation.ReconciliationCheck;
import com.ecotrace.reconciliation.ReconciliationContext;
import com.ecotrace.reconciliation.ShipmentEvidence;
import com.ecotrace.reconciliation.ShipmentMatchClient;
import com.ecotrace.reconciliation.domain.ThresholdKey;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
@Order(30)
public class ShipmentMatchCheck implements ReconciliationCheck {

    public static final String CODE = "SHIPMENT_MATCH";
    private static final int BATCH_LIMIT = 32;
    private static final Comparator<ActivityData> ACTIVITY_ID = Comparator.comparing(a -> a.getId().toString());
    private static final Comparator<Candidate> NUMERIC_ORDER = Comparator
            .comparing(Candidate::weightDeviationPct).thenComparingLong(Candidate::daysApart);
    private static final Comparator<RankedCandidate> RANKING = Comparator
            .comparingInt(RankedCandidate::matchCount).reversed()
            .thenComparing(RankedCandidate::candidate, NUMERIC_ORDER);

    private final UnitConverter units;
    private final ShipmentMatchClient client;

    public ShipmentMatchCheck(UnitConverter units, ShipmentMatchClient client) {
        this.units = units;
        this.client = client;
    }

    @Override
    public String code() {
        return CODE;
    }

    private record Candidate(ActivityData material, BigDecimal weightDeviationPct, long daysApart,
                             ShipmentEvidence evidence) {
        MaterialToCompare request() {
            return new MaterialToCompare(material.getId(), evidence.name(), evidence.group());
        }
    }

    private record Shipment(ActivityData activity, ShipmentEvidence evidence, List<Candidate> candidates) {
        boolean needsComparison() {
            return candidates.size() <= BATCH_LIMIT
                    && candidates.stream().anyMatch(c -> evidence.canCompare(c.evidence()));
        }

        ShipmentToCompare request() {
            return new ShipmentToCompare(activity.getId(), evidence.name(), evidence.group(),
                    candidates.stream().map(Candidate::request).toList());
        }
    }

    private record RankedCandidate(Candidate candidate, EvidenceMatch party, EvidenceMatch cargo) {
        boolean conflicts() {
            return party == EvidenceMatch.DIFFERENT || cargo == EvidenceMatch.DIFFERENT;
        }

        int matchCount() {
            int count = party == EvidenceMatch.MATCH ? 1 : 0;
            return cargo == EvidenceMatch.MATCH ? count + 1 : count;
        }
    }

    private record Decision(Shipment shipment, String reason, RankedCandidate match, List<Candidate> related) {
        static Decision warning(Shipment shipment, String reason, List<Candidate> related) {
            return new Decision(shipment, reason, null, related);
        }
    }

    @Override
    public CheckResult run(ReconciliationContext ctx) {
        List<ActivityData> transport = ctx.activitiesOf(ActivityCategory.UPSTREAM_TRANSPORT);
        List<ActivityData> shipments = transport.stream()
                .filter(s -> weightKg(s) != null)
                .sorted(Comparator.comparing(ActivityData::getActivityDate).thenComparing(ACTIVITY_ID))
                .toList();
        int skipped = transport.size() - shipments.size();
        if (shipments.isEmpty()) {
            return new CheckResult(CODE, CheckStatus.SKIPPED,
                    "Không có vận đơn chở nguyên liệu vào (có ghi khối lượng) trong kỳ.",
                    "No inbound bills of lading with cargo weight in this period.",
                    null, null, null, Map.of("skippedNoWeight", skipped), List.of(), List.of());
        }
        List<ActivityData> materials = ctx.activitiesOf(ActivityCategory.PURCHASED_MATERIAL);
        BigDecimal tolerance = ctx.norms().threshold(ThresholdKey.SHIPMENT_WEIGHT_TOLERANCE_PCT);
        long window = ctx.norms().threshold(ThresholdKey.SHIPMENT_DATE_WINDOW_DAYS).longValue();
        List<Shipment> work = shipments.stream().map(s -> new Shipment(s, ShipmentEvidence.shipment(s),
                candidates(s, materials, tolerance, window))).toList();
        var comparisons = compare(work);
        List<Decision> decisions = new ArrayList<>();
        Set<UUID> usedDocuments = new HashSet<>();
        Set<UUID> usedActivities = new HashSet<>();
        for (Shipment shipment : work) {
            Decision decision = decide(shipment, comparisons.get(shipment.activity().getId()),
                    usedDocuments, usedActivities);
            decisions.add(decision);
            if (decision.match() != null) {
                ActivityData material = decision.match().candidate().material();
                usedActivities.add(material.getId());
                if (material.getSourceDocumentId() != null) usedDocuments.add(material.getSourceDocumentId());
            }
        }
        return report(decisions, skipped, tolerance, window);
    }

    private List<Candidate> candidates(ActivityData shipment, List<ActivityData> materials,
                                       BigDecimal tolerance, long window) {
        BigDecimal shipped = weightKg(shipment);
        List<Candidate> candidates = new ArrayList<>();
        for (ActivityData material : materials) {
            if (!Objects.equals(shipment.getFacilityId(), material.getFacilityId())) continue;
            UUID document = shipment.getSourceDocumentId();
            if (document != null && document.equals(material.getSourceDocumentId())) continue;
            long days = Math.abs(ChronoUnit.DAYS.between(shipment.getActivityDate(), material.getActivityDate()));
            if (days > window) continue;
            BigDecimal invoiced = CheckSupport.sum(List.of(material), "kg", units);
            if (invoiced.signum() <= 0) continue;
            BigDecimal deviation = CheckSupport.deviationPct(shipped, invoiced).abs();
            if (deviation.compareTo(tolerance) <= 0) {
                candidates.add(new Candidate(material, deviation, days, ShipmentEvidence.material(material)));
            }
        }
        candidates.sort(NUMERIC_ORDER.thenComparing(Candidate::material, ACTIVITY_ID));
        return candidates;
    }

    private Map<UUID, Map<UUID, MaterialComparison>> compare(List<Shipment> shipments) {
        List<ShipmentToCompare> requests = shipments.stream().filter(Shipment::needsComparison)
                .map(Shipment::request).toList();
        Map<UUID, Map<UUID, MaterialComparison>> comparisons = new HashMap<>();
        for (int offset = 0; offset < requests.size(); offset += BATCH_LIMIT) {
            List<ShipmentToCompare> batch = requests.subList(offset, Math.min(offset + BATCH_LIMIT, requests.size()));
            ShipmentMatchResponse response = client.compare(new ShipmentMatchRequest(batch)).orElse(null);
            var verified = validate(batch, response);
            if (verified == null) break;
            comparisons.putAll(verified);
        }
        return comparisons;
    }

    private static Map<UUID, Map<UUID, MaterialComparison>> validate(List<ShipmentToCompare> batch,
                                                                    ShipmentMatchResponse response) {
        if (response == null || response.shipments() == null || response.shipments().size() != batch.size()) return null;
        Map<UUID, Set<UUID>> expected = new HashMap<>();
        batch.forEach(s -> expected.put(s.shipmentId(), s.candidates().stream()
                .map(MaterialToCompare::materialId).collect(Collectors.toSet())));
        Map<UUID, Map<UUID, MaterialComparison>> verified = new HashMap<>();
        for (ShipmentComparisons shipment : response.shipments()) {
            if (shipment == null || shipment.comparisons() == null) return null;
            Set<UUID> ids = expected.remove(shipment.shipmentId());
            if (ids == null || ids.size() != shipment.comparisons().size()) return null;
            Map<UUID, MaterialComparison> scores = new HashMap<>();
            for (MaterialComparison score : shipment.comparisons()) {
                if (score == null || !ids.remove(score.materialId()) || score.party() == null || score.cargo() == null) {
                    return null;
                }
                scores.put(score.materialId(), score);
            }
            verified.put(shipment.shipmentId(), scores);
        }
        return verified;
    }

    private static Decision decide(Shipment shipment, Map<UUID, MaterialComparison> comparisons,
                                   Set<UUID> usedDocuments, Set<UUID> usedActivities) {
        var candidates = shipment.candidates();
        if (candidates.isEmpty()) return Decision.warning(shipment, "NO_ELIGIBLE_CANDIDATE", List.of());
        List<Candidate> available = candidates.stream().filter(c ->
                !usedActivities.contains(c.material().getId())
                        && !usedDocuments.contains(c.material().getSourceDocumentId())).toList();
        if (available.isEmpty()) return Decision.warning(shipment, "ALREADY_USED", candidates);
        if (candidates.size() > BATCH_LIMIT) return Decision.warning(shipment, "TOO_MANY_CANDIDATES", candidates);
        if (shipment.needsComparison() && comparisons == null) {
            return Decision.warning(shipment, "EVIDENCE_UNAVAILABLE", candidates);
        }
        List<RankedCandidate> ranked = available.stream().map(c -> rank(c, comparisons))
                .filter(c -> !c.conflicts()).sorted(RANKING).toList();
        if (ranked.isEmpty()) return Decision.warning(shipment, "CONFLICTING_EVIDENCE", candidates);
        RankedCandidate best = ranked.getFirst();
        List<Candidate> tied = ranked.stream().takeWhile(c -> RANKING.compare(best, c) == 0)
                .map(RankedCandidate::candidate).toList();
        if (tied.size() > 1) return Decision.warning(shipment, "AMBIGUOUS", tied);
        return new Decision(shipment, best.matchCount() == 0 ? "NUMERIC_MATCH" : "CONTEXT_MATCH", best, List.of());
    }

    private static RankedCandidate rank(Candidate candidate, Map<UUID, MaterialComparison> comparisons) {
        if (comparisons == null) return new RankedCandidate(candidate, EvidenceMatch.UNKNOWN, EvidenceMatch.UNKNOWN);
        var comparison = comparisons.get(candidate.material().getId());
        return new RankedCandidate(candidate, comparison.party(), comparison.cargo());
    }

    private static CheckResult report(List<Decision> decisions, int skipped, BigDecimal tolerance, long window) {
        List<Decision> matched = decisions.stream().filter(d -> d.match() != null).toList();
        List<Decision> unmatched = decisions.stream().filter(d -> d.match() == null).toList();
        List<ActivityData> unmatchedShipments = unmatched.stream().map(d -> d.shipment().activity()).toList();
        List<ActivityData> related = new ArrayList<>();
        decisions.forEach(d -> {
            related.add(d.shipment().activity());
            if (d.match() != null) related.add(d.match().candidate().material());
            else d.related().stream().limit(BATCH_LIMIT).map(Candidate::material).forEach(related::add);
        });
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("shipments", decisions.size());
        details.put("matched", matched.size());
        details.put("unmatched", unmatched.size());
        details.put("weightTolerancePct", tolerance);
        details.put("dateWindowDays", window);
        details.put("skippedNoWeight", skipped);
        details.put("pairs", matched.stream().map(ShipmentMatchCheck::pairDetails).toList());
        details.put("unmatchedShipmentIds", CheckSupport.activityIds(unmatchedShipments));
        details.put("unmatchedDetails", unmatched.stream().map(ShipmentMatchCheck::warningDetails).toList());

        boolean passed = unmatched.isEmpty();
        String message = passed ? "Tất cả %d vận đơn đều khớp với hóa đơn nguyên liệu.".formatted(decisions.size())
                : "Có %d/%d vận đơn cần kiểm tra.".formatted(unmatched.size(), decisions.size());
        String messageEn = passed ? "All %d bills of lading match a material invoice.".formatted(decisions.size())
                : "%d of %d bills of lading need review.".formatted(unmatched.size(), decisions.size());
        List<ActivityData> visibleShipments = passed
                ? decisions.stream().map(d -> d.shipment().activity()).toList() : unmatchedShipments;
        return new CheckResult(CODE, passed ? CheckStatus.PASSED : CheckStatus.WARNING, message, messageEn,
                BigDecimal.valueOf(decisions.size()), BigDecimal.valueOf(matched.size()), null, details,
                CheckSupport.activityIds(visibleShipments), CheckSupport.documentIds(related));
    }

    private static Map<String, Object> pairDetails(Decision decision) {
        RankedCandidate matched = decision.match();
        Candidate candidate = matched.candidate();
        Map<String, Object> out = reference("shipment", decision.shipment().activity());
        out.putAll(reference("material", candidate.material()));
        out.put("weightDeviationPct", candidate.weightDeviationPct());
        out.put("daysApart", candidate.daysApart());
        out.put("reason", decision.reason());
        out.put("party", matched.party());
        out.put("cargo", matched.cargo());
        return out;
    }

    private static Map<String, Object> warningDetails(Decision decision) {
        Map<String, Object> out = reference("shipment", decision.shipment().activity());
        out.put("reason", decision.reason());
        out.put("candidateCount", decision.shipment().candidates().size());
        out.put("candidates", decision.related().stream().limit(BATCH_LIMIT)
                .map(c -> reference("material", c.material())).toList());
        return out;
    }

    private static Map<String, Object> reference(String prefix, ActivityData activity) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(prefix + "ActivityId", activity.getId());
        out.put(prefix + "DocumentId", activity.getSourceDocumentId());
        return out;
    }

    /** Cargo weight stored on the entry form, independent of the activity's tonne-km quantity. */
    static BigDecimal weightKg(ActivityData shipment) {
        Map<String, Object> metadata = shipment.getMetadata();
        Object form = metadata.get("form");
        Object raw = form instanceof Map<?, ?> fields ? fields.get("weightKg") : metadata.get("weightKg");
        if (raw == null) return null;
        try {
            BigDecimal weight = new BigDecimal(raw.toString().trim());
            return weight.signum() > 0 ? weight : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
