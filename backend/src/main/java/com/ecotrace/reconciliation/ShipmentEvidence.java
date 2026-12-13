package com.ecotrace.reconciliation;

import com.ecotrace.activity.domain.ActivityData;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Names are role-specific. A carrier is never used in place of the shipper. */
public record ShipmentEvidence(String name, String group) {
    private static final Set<String> GROUPS = Set.of("COTTON", "POLYESTER", "STEEL", "STEEL_EAF", "ALUMINIUM",
            "PLASTIC", "PAPER", "MDF", "PLYWOOD", "WOOD_SAWN");

    public static Map<String, Object> snapshot(Map<String, Object> form, Map<String, Object> extraction) {
        Map<?, ?> data = extraction == null ? Map.of() : map(extraction.get("data"));
        boolean hasShipper = form.containsKey("shipperName");
        boolean hasCargo = form.containsKey("cargoGroup");
        String shipper = name(hasShipper ? form.get("shipperName") : data.get("shipper_name"));
        String cargo = group(hasCargo ? form.get("cargoGroup") : data.get("cargo_group"));
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("shipperName", shipper);
        snapshot.put("cargoGroup", cargo);
        snapshot.put("shipperSource", source(shipper, hasShipper));
        snapshot.put("cargoSource", source(cargo, hasCargo));
        return snapshot;
    }

    public static ShipmentEvidence shipment(ActivityData activity) {
        Map<String, Object> metadata = activity.getMetadata();
        Object saved = metadata.get("shipmentEvidence");
        Map<?, ?> evidence = saved instanceof Map<?, ?> snapshot ? snapshot : map(metadata.get("form"));
        return new ShipmentEvidence(name(evidence.get("shipperName")), group(evidence.get("cargoGroup")));
    }

    public static ShipmentEvidence material(ActivityData activity) {
        Map<?, ?> form = map(activity.getMetadata().get("form"));
        Object material = form.get("materialGroup");
        if (material == null || material instanceof String text && text.isBlank()) {
            material = activity.getSubCategory();
        }
        return new ShipmentEvidence(name(form.get("supplier")), group(material));
    }

    public boolean canCompare(ShipmentEvidence other) {
        return (name != null && other.name != null) || (group != null && other.group != null);
    }

    private static Map<?, ?> map(Object value) {
        return value instanceof Map<?, ?> map ? map : Map.of();
    }

    private static String name(Object value) {
        if (!(value instanceof String text)) return null;
        String clean = text.strip();
        return clean.isEmpty() || clean.codePointCount(0, clean.length()) > 256 ? null : clean;
    }

    private static String group(Object value) {
        if (!(value instanceof String text)) return null;
        String key = text.strip().toUpperCase(Locale.ROOT);
        return GROUPS.contains(key) ? key : null;
    }

    private static String source(String value, boolean fromForm) {
        if (value == null) return "MISSING";
        return fromForm ? "FORM" : "AI_DRAFT";
    }
}
