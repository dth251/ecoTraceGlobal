package com.ecotrace.reconciliation;

import com.ecotrace.common.tenant.TenantContext;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.service.OrganizationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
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

    public ReconciliationController(NormService normService, ReconciliationService reconciliation,
                                    OrganizationService organizationService) {
        this.normService = normService;
        this.reconciliation = reconciliation;
        this.organizationService = organizationService;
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
}
