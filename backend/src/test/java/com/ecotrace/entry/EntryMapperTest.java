package com.ecotrace.entry;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.document.domain.Document.DocType;
import com.ecotrace.validation.ElectricityRules;
import com.ecotrace.validation.FuelRules;
import com.ecotrace.validation.ValidationIssue;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EntryMapperTest {

    private final EntryMapper mapper = new EntryMapper(new ElectricityRules(), new FuelRules());
    private final LocalDate start = LocalDate.of(2026, 7, 1);
    private final LocalDate end = LocalDate.of(2026, 9, 30);

    @Test
    void separatesTextileInputsWhileKeepingLegacyCotton() {
        assertThat(EntryMapper.materialOf("COTTON")).isEqualTo("COTTON");
        assertThat(EntryMapper.materialOf("bông xơ loại 1")).isEqualTo("COTTON_FIBRE");
        assertThat(EntryMapper.materialOf("MAT_COTTON cotton yarn")).isEqualTo("COTTON_YARN");
        assertThat(EntryMapper.materialOf("xơ polyester tái chế")).isEqualTo("POLYESTER_RECYCLED");
        assertThat(EntryMapper.materialOf("polyester nguyên sinh")).isEqualTo("POLYESTER");
    }

    private static boolean hasError(List<ValidationIssue> issues, String code) {
        return issues.stream().anyMatch(i -> i.level() == ValidationIssue.Level.ERROR && i.code().equals(code));
    }

    @Test
    void prefillsElectricityFormFromAiDraftAndMapsReviewFields() {
        Map<String, Object> ai = Map.of("doc_type", "ELECTRICITY_BILL", "data", Map.of(
                "supplier", "EVN HCMC", "invoice_date", "2026-08-05", "quantity", 12500, "unit", "kWh",
                "review_fields", List.of("quantity")));
        Map<String, Object> form = mapper.formFromAi(DocType.ELECTRICITY_BILL, ai);

        assertThat(form).containsEntry("supplierName", "EVN HCMC").containsEntry("startDate", "2026-08-01")
                .containsEntry("endDate", "2026-08-05");
        assertThat((BigDecimal) form.get("totalKwh")).isEqualByComparingTo("12500");
        // tên trường form của hóa đơn điện (ô kWh), không phải tên trường AI
        assertThat(mapper.aiReviewFields(DocType.ELECTRICITY_BILL, ai)).containsExactly("totalKwh");
        assertThat(mapper.aiReviewFields(DocType.FUEL_INVOICE, ai)).containsExactly("quantity");
        assertThat(EntryMapper.docTypeOf(ai)).isEqualTo(DocType.ELECTRICITY_BILL);
    }

    @Test
    void electricityEntryBecomesKwhActivityOnTheBillEndDate() {
        Map<String, Object> form = Map.of("startDate", "2026-08-01", "endDate", "2026-08-31", "totalKwh", 12500);
        assertThat(mapper.validate(DocType.ELECTRICITY_BILL, form, start, end)).isEmpty();
        var a = mapper.toActivity(DocType.ELECTRICITY_BILL, form);
        assertThat(a.category()).isEqualTo(ActivityCategory.ELECTRICITY);
        assertThat(a.unit()).isEqualTo("kWh");
        assertThat(a.activityDate()).isEqualTo(LocalDate.of(2026, 8, 31));
    }

    @Test
    void rejectsDatesOutsideThePeriodAndNonPositiveQuantities() {
        Map<String, Object> form = Map.of("supplier", "Petrolimex", "date", "2026-10-02", "fuelType", "DIESEL", "quantity", 0);
        List<ValidationIssue> issues = mapper.validate(DocType.FUEL_INVOICE, form, start, end);
        assertThat(hasError(issues, "OUTSIDE_PERIOD")).isTrue();
        assertThat(hasError(issues, "NON_POSITIVE")).isTrue();
    }

    @Test
    void billOfLadingNeedsDistanceAndBecomesTonneKm() {
        Map<String, Object> form = new HashMap<>(Map.of("mode", "SEA", "weightKg", 12000, "date", "2026-09-10"));
        assertThat(hasError(mapper.validate(DocType.BILL_OF_LADING, form, start, end), "NON_POSITIVE")).isTrue();

        form.put("distanceKm", 17000);
        assertThat(mapper.validate(DocType.BILL_OF_LADING, form, start, end)).isEmpty();
        var a = mapper.toActivity(DocType.BILL_OF_LADING, form);
        assertThat(a.category()).isEqualTo(ActivityCategory.UPSTREAM_TRANSPORT);
        assertThat(a.quantity()).isEqualByComparingTo("204000"); // 12 tấn × 17.000 km
        assertThat(a.unit()).isEqualTo("tkm");
    }

    @Test
    void unknownMaterialUsesDefaultFactorWithAWarning() {
        Map<String, Object> form = Map.of("materialGroup", "Phụ kiện đóng gói", "quantityKg", 500, "date", "2026-07-20");
        List<ValidationIssue> issues = mapper.validate(DocType.MATERIAL_INVOICE, form, start, end);
        assertThat(issues).singleElement().satisfies(i -> {
            assertThat(i.level()).isEqualTo(ValidationIssue.Level.WARNING);
            assertThat(i.code()).isEqualTo("DEFAULT_FACTOR");
        });
        assertThat(EntryMapper.materialOf("Thép cuộn cán nóng")).isEqualTo("STEEL");
        assertThat(EntryMapper.materialOf("PAPER")).isEqualTo("PAPER");
        assertThat(EntryMapper.materialOf("MAT_PAPER Thùng carton")).isEqualTo("PAPER"); // "paper" chứa "pe" nhưng không phải nhựa
        assertThat(EntryMapper.materialOf("Hạt PE tái sinh")).isEqualTo("PLASTIC");
        assertThat(mapper.toActivity(DocType.MATERIAL_INVOICE, form).subCategory()).isEqualTo("GENERIC");
    }

    @Test
    void recognisesMaterialGroupsOfPilotIndustries() {
        assertThat(EntryMapper.materialOf("Phôi thép lò điện")).isEqualTo("STEEL_EAF");
        assertThat(EntryMapper.materialOf("Thép phế liệu loại 1")).isEqualTo("STEEL_EAF");
        assertThat(EntryMapper.materialOf("Nhôm thỏi A7")).isEqualTo("ALUMINIUM");
        assertThat(EntryMapper.materialOf("Nhôm tái chế dạng thanh")).isEqualTo("ALUMINIUM_RECYCLED");
        assertThat(EntryMapper.materialOf("Sợi polyester 150D")).isEqualTo("POLYESTER");
        assertThat(EntryMapper.materialOf("Vải 100% cotton")).isEqualTo("COTTON");
        assertThat(EntryMapper.materialOf("Gỗ keo xẻ sấy")).isEqualTo("WOOD_SAWN");
        assertThat(EntryMapper.materialOf("Ván ép phủ phim")).isEqualTo("PLYWOOD");
        assertThat(EntryMapper.materialOf("Ván MDF chống ẩm")).isEqualTo("MDF");
        assertThat(EntryMapper.materialOf("MDF")).isEqualTo("MDF");
        assertThat(EntryMapper.materialOf("Thép cuộn cán nóng")).isEqualTo("STEEL");
    }

    @Test
    void otherDocumentTypeCannotBeEntered() {
        assertThat(hasError(mapper.validate(DocType.OTHER, Map.of(), start, end), "UNSUPPORTED_DOC_TYPE")).isTrue();
    }

    @Test
    void readsVietnameseDayMonthYearDates() {
        assertThat(EntryMapper.parseDate("05/08/2026")).isEqualTo(LocalDate.of(2026, 8, 5));
        assertThat(EntryMapper.parseDate("not a date")).isNull();
    }

    private static Map<String, Object> review(String status, Double pError, String... reasons) {
        Map<String, Object> m = new HashMap<>();
        m.put("status", status);
        m.put("p_error", pError);
        m.put("reasons", List.of(reasons));
        return m;
    }

    @Test
    void mapsAiFieldStatusToElectricityFormFieldsWorstWins() {
        Map<String, Object> ai = Map.of("doc_type", "ELECTRICITY_BILL",
                "field_status", Map.of(
                        "quantity", review("AUTO_APPROVED", 0.0017),
                        "unit", review("NEEDS_REVIEW", 0.02, "unit_mismatch"),
                        "invoice_date", review("AUTO_APPROVED", 0.0022),
                        "supplier", review("NOT_SCORED", null, "not_scored"),
                        "amount", review("AUTO_APPROVED", 0.003)),
                "auto_approve", Map.of("available", true, "model_version", "a5-v1", "threshold", 0.0095,
                        "target_error_rate", 0.01));

        Map<String, Map<String, Object>> fs = mapper.formFieldStatus(DocType.ELECTRICITY_BILL, ai);
        // số kWh lấy từ quantity + unit: đơn vị bị gắn cờ nên cả ô kWh vàng
        assertThat(fs.get("totalKwh")).containsEntry("status", "NEEDS_REVIEW").containsEntry("pError", 0.02)
                .containsEntry("reasons", List.of("unit_mismatch")).containsEntry("aiFields", List.of("quantity", "unit"));
        assertThat(fs.get("endDate")).containsEntry("status", "AUTO_APPROVED").containsEntry("reasons", List.of());
        assertThat(fs.get("supplierName")).containsEntry("status", "NOT_SCORED");
        // trường không có trên form (amount) và trường form không lấy từ AI (startDate) không xuất hiện
        assertThat(fs).containsOnlyKeys("totalKwh", "endDate", "supplierName");
        assertThat(mapper.autoApproveInfo(ai)).containsEntry("available", true).containsEntry("modelVersion", "a5-v1")
                .containsEntry("targetErrorRate", 0.01);
    }

    @Test
    void missingOrInvalidFieldStatusMeansReviewEverything() {
        Map<String, Object> oldDraft = Map.of("doc_type", "FUEL_INVOICE", "data", Map.of("quantity", 100));
        assertThat(mapper.formFieldStatus(DocType.FUEL_INVOICE, oldDraft)).isEmpty();
        assertThat(mapper.autoApproveInfo(oldDraft)).containsEntry("available", false);
        assertThat(mapper.autoApproveInfo(null)).containsEntry("available", false);

        Map<String, Object> odd = Map.of("field_status", Map.of("quantity", review("GREEN", 0.001)));
        assertThat(mapper.formFieldStatus(DocType.FUEL_INVOICE, odd).get("quantity")).containsEntry("status", "NOT_SCORED");
        assertThat(mapper.formFieldStatus(DocType.OTHER, odd)).isEmpty();
    }

    @Test
    void mapsBillOfLadingAndMaterialFields() {
        Map<String, Object> bol = Map.of("field_status", Map.of("weight_kg", review("AUTO_APPROVED", 0.001),
                "distance_km", review("NEEDS_REVIEW", null, "missing_distance"), "transport_mode", review("AUTO_APPROVED", 0.001)));
        assertThat(mapper.formFieldStatus(DocType.BILL_OF_LADING, bol)).containsOnlyKeys("weightKg", "distanceKm", "mode");

        Map<String, Object> mat = Map.of("field_status", Map.of("material_type", review("AUTO_APPROVED", 0.001),
                "factor_code", review("NEEDS_REVIEW", 0.3, "generic_factor")));
        assertThat(mapper.formFieldStatus(DocType.MATERIAL_INVOICE, mat).get("materialGroup"))
                .containsEntry("status", "NEEDS_REVIEW").containsEntry("reasons", List.of("generic_factor"));
    }
}
