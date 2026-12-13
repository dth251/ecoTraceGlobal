package com.ecotrace.reconciliation;

import com.ecotrace.common.exception.ApiException;
import com.ecotrace.common.tenant.TenantContext;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.service.OrganizationService;
import com.ecotrace.reconciliation.ExplanationDtos.ExplainedReport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** API đối chiếu chéo (module B): dữ liệu cho thẻ "Kiểm tra hồ sơ" trên Dashboard. */
@Tag(name = "Reconciliation")
@RestController
public class ReconciliationController {

    private final NormService normService;
    private final ReconciliationService reconciliation;
    private final OrganizationService organizationService;
    private final ReconciliationExplanationService explanations;

    public ReconciliationController(NormService normService, ReconciliationService reconciliation,
                                    OrganizationService organizationService,
                                    ReconciliationExplanationService explanations) {
        this.normService = normService;
        this.reconciliation = reconciliation;
        this.organizationService = organizationService;
        this.explanations = explanations;
    }

    /** Định mức và ngưỡng đang áp dụng cho doanh nghiệp (đã gộp định mức tự khai và mặc định của ngành). */
    @GetMapping("/reconciliation/norms")
    public EffectiveNorms norms() {
        return normService.effectiveNorms(TenantContext.organizationId());
    }

    /** B8 – Chạy toàn bộ kiểm tra đối chiếu chéo cho một kỳ của doanh nghiệp đang đăng nhập. */
    @Operation(summary = "Kết quả đối chiếu chéo của kỳ (cân bằng vật chất, điện/tấn, vận đơn, liên tục theo kỳ)")
    @GetMapping("/reconciliation")
    public ReconciliationReport report(@RequestParam UUID periodId) {
        ReportingPeriod period = organizationService.requirePeriod(periodId);
        return reconciliation.run(TenantContext.organizationId(), period);
    }

    @PostMapping("/reconciliation/explain")
    @Operation(summary = "Recheck a period and explain its reconciliation results")
    public ResponseEntity<ExplainedReport> explain(
            @RequestParam(name = "periodId", required = false) String periodId,
            @RequestBody(required = false) byte[] body, HttpServletRequest request) {
        String[] periods = request.getParameterValues("periodId");
        if (periods == null || periods.length != 1 || request.getParameterMap().size() != 1
                || request.getQueryString() == null || request.getContentLengthLong() > 0
                || (body != null && body.length != 0)) {
            throw invalidExplanationRequest();
        }
        UUID id;
        try {
            if (periodId == null) throw invalidExplanationRequest();
            id = UUID.fromString(periodId);
        } catch (IllegalArgumentException e) {
            throw invalidExplanationRequest();
        }
        if (!id.toString().equalsIgnoreCase(periodId)) throw invalidExplanationRequest();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(explanations.explain(id));
    }

    private static ApiException invalidExplanationRequest() {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                "Provide one periodId UUID and an empty request body");
    }
}
