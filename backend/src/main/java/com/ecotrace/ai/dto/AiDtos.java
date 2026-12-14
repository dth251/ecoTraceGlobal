package com.ecotrace.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AiDtos {

    public enum EvidenceMatch { MATCH, UNKNOWN, DIFFERENT }

    public record ShipmentMatchRequest(List<ShipmentToCompare> shipments) {}

    public record ShipmentToCompare(
            @JsonProperty("shipment_id") UUID shipmentId,
            @JsonProperty("shipper_name") @JsonInclude(JsonInclude.Include.ALWAYS) String shipperName,
            @JsonProperty("cargo_group") @JsonInclude(JsonInclude.Include.ALWAYS) String cargoGroup,
            List<MaterialToCompare> candidates) {}

    public record MaterialToCompare(
            @JsonProperty("material_id") UUID materialId,
            @JsonProperty("seller_name") @JsonInclude(JsonInclude.Include.ALWAYS) String sellerName,
            @JsonProperty("material_group") @JsonInclude(JsonInclude.Include.ALWAYS) String materialGroup) {}

    public record ShipmentMatchResponse(List<ShipmentComparisons> shipments) {}

    public record ShipmentComparisons(
            @JsonProperty("shipment_id") UUID shipmentId, List<MaterialComparison> comparisons) {}

    public record MaterialComparison(
            @JsonProperty("material_id") UUID materialId, EvidenceMatch party, EvidenceMatch cargo) {}

    public record ExplainReconciliationRequest(List<ExplanationInput> items) {}

    public record ExplanationInput(
            String key, String code, String status, String reason, Map<String, String> facts,
            @JsonProperty("document_ids") List<UUID> documentIds) {}

    public record ExplainReconciliationResponse(List<ExplanationOutput> items) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ExplanationOutput(
            String key, String code, String status, String reason, String source, String action,
            @JsonProperty("text_vi") String textVi,
            @JsonProperty("text_en") String textEn,
            @JsonProperty("next_vi") String nextVi,
            @JsonProperty("next_en") String nextEn,
            @JsonProperty("document_ids") List<UUID> documentIds) {}

    private AiDtos() {}

    public record ClassifyRequest(
            String description,
            String unit,
            @JsonProperty("activity_type") String activityType
    ) {}

    public record ClassifyResponse(
            Short scope,
            @JsonProperty("factor_code") String factorCode,
            Double confidence,
            String reasoning,
            @JsonProperty("factor_match") FactorMatch factorMatch
    ) {}

    public record FactorMatch(
            @JsonProperty("catalog_version") String catalogVersion,
            @JsonProperty("retrieved_codes") List<String> retrievedCodes,
            List<FactorCandidate> candidates,
            String retrieval,
            String reranker,
            @JsonProperty("recommended_code") String recommendedCode,
            @JsonProperty("needs_review") boolean needsReview,
            String reason,
            @JsonProperty("fallback_stages") List<String> fallbackStages
    ) {}

    public record FactorCandidate(
            String code,
            @JsonProperty("backend_code") String backendCode,
            String category,
            String unit,
            String description
    ) {}

    public record OptimizeRequest(
            @JsonProperty("inventory_summary") Map<String, Double> inventorySummary,
            String language,
            @JsonProperty("max_suggestions") Integer maxSuggestions
    ) {}

    public record SuggestionItem(
            String title,
            String description,
            @JsonProperty("target_factor_code") String targetFactorCode,
            @JsonProperty("reduction_potential_pct") Double reductionPotentialPct,
            @JsonProperty("difficulty") String difficulty
    ) {}

    public record OptimizeResponse(
            List<SuggestionItem> suggestions,
            String summary
    ) {}

    public record LineItem(
            String description,
            Double quantity,
            String unit,
            @JsonProperty("factor_code") String factorCode,
            Double confidence
    ) {}

    public record ExtractionResponse(
            @JsonProperty("doc_type") String docType,
            @JsonProperty("supplier_name") String supplierName,
            @JsonProperty("invoice_no") String invoiceNo,
            @JsonProperty("invoice_date") String invoiceDate,
            @JsonProperty("total_amount") Double totalAmount,
            String currency,
            List<LineItem> lines,
            @JsonProperty("overall_confidence") Double overallConfidence,
            // Khối dữ liệu đầy đủ của AI (scope, factor_code, review_fields...) cho bản nháp và ước tính CO2e
            Map<String, Object> data,
            // A6: trạng thái xanh/vàng của từng trường (theo tên trường trong `data`) và mô hình tự duyệt đã dùng
            @JsonProperty("field_status") Map<String, FieldReview> fieldStatus,
            @JsonProperty("auto_approve") AutoApproveInfo autoApprove
    ) {}

    /** A6: AUTO_APPROVED (xanh), NEEDS_REVIEW (vàng, có lý do), NOT_SCORED (chưa chấm được, hiển thị như vàng). */
    public record FieldReview(
            String status,
            @JsonProperty("p_error") Double pError,
            List<String> reasons
    ) {}

    public record AutoApproveInfo(
            Boolean available,
            @JsonProperty("model_version") String modelVersion,
            Double threshold,
            @JsonProperty("target_error_rate") Double targetErrorRate
    ) {}

    /** Ảnh chụp dữ liệu của kỳ và sản phẩm gửi sang AI service để xét điều kiện cấp hộ chiếu. Trường null nghĩa là chưa có dữ liệu. */
    public record PassportReadinessRequest(
            @JsonProperty("period_locked") Boolean periodLocked,
            @JsonProperty("documents_pending") Integer documentsPending,
            @JsonProperty("documents_rejected") Integer documentsRejected,
            @JsonProperty("activities_total") Integer activitiesTotal,
            @JsonProperty("activities_without_factor") Integer activitiesWithoutFactor,
            @JsonProperty("months_expected") Integer monthsExpected,
            @JsonProperty("months_covered") Integer monthsCovered,
            @JsonProperty("precursors_required") Boolean precursorsRequired,
            @JsonProperty("precursors_covered") Boolean precursorsCovered,
            @JsonProperty("actual_data_share") Double actualDataShare,
            @JsonProperty("unconfirmed_ai_records") Integer unconfirmedAiRecords,
            @JsonProperty("records_without_source") Integer recordsWithoutSource,
            @JsonProperty("production_output_present") Boolean productionOutputPresent,
            @JsonProperty("allocation_method") String allocationMethod,
            @JsonProperty("allocation_error_pct") Double allocationErrorPct,
            @JsonProperty("unresolved_anomalies") Integer unresolvedAnomalies,
            @JsonProperty("cross_check_failed") Integer crossCheckFailed,
            @JsonProperty("cross_check_warnings") Integer crossCheckWarnings,
            String stage,
            @JsonProperty("signature_valid") Boolean signatureValid,
            boolean revoked,
            String verification,
            @JsonProperty("verifier_name") String verifierName,
            String language
    ) {}

    public record ReadinessCheck(
            String code,
            String title,
            String status, // PASSED, FAILED
            String message,
            String action,
            int weight,
            double earned
    ) {}

    public record ReadinessReason(String code, String title, String message, String action) {}

    public record PassportReadinessResponse(
            String decision, // ISSUED, PROVISIONAL, NOT_ISSUED
            @JsonProperty("can_issue") boolean canIssue,
            int score,
            @JsonProperty("min_score") int minScore,
            List<ReadinessCheck> checks,
            List<String> blockers,
            List<ReadinessReason> reasons,
            @JsonProperty("overall_assessment") String overallAssessment,
            String source, // AI, RULES
            boolean mock
    ) {}

    // --- M2: phát hiện bất thường theo tháng (POST /ai/anomalies) ---

    public record AnomalyActivity(
            String id,
            String category,
            @JsonProperty("sub_category") String subCategory,
            double quantity,
            String unit,
            String date // YYYY-MM-DD
    ) {}

    public record AnomalyProduction(
            @JsonProperty("period_start") String periodStart,
            @JsonProperty("period_end") String periodEnd,
            double tonnes
    ) {}

    public record AnomalyRequest(
            @JsonProperty("period_start") String periodStart,
            @JsonProperty("period_end") String periodEnd,
            List<AnomalyActivity> activities,
            List<AnomalyProduction> production,
            String language
    ) {}

    public record AnomalyItem(
            String type, // SPIKE, DROP, RATIO_SHIFT, INTENSITY, NEAR_DUPLICATE, UNUSUAL_MONTH
            String severity,
            String series,
            String month,
            Double value,
            Double baseline,
            Double score,
            String hint, // EXTRA_ZERO, MISSING_ZERO, UNIT_1000
            @JsonProperty("activity_ids") List<String> activityIds,
            String message,
            @JsonProperty("message_en") String messageEn
    ) {}

    public record AnomalyResponse(
            List<AnomalyItem> anomalies,
            @JsonProperty("months_analyzed") int monthsAnalyzed,
            @JsonProperty("series_analyzed") int seriesAnalyzed,
            List<String> methods
    ) {}
}
