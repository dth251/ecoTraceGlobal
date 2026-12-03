package com.ecotrace.reconciliation;

import com.ecotrace.common.tenant.TenantContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** API đối chiếu chéo (module B). */
@Tag(name = "Reconciliation")
@RestController
public class ReconciliationController {

    private final NormService normService;

    public ReconciliationController(NormService normService) {
        this.normService = normService;
    }

    /** Định mức và ngưỡng đang áp dụng cho doanh nghiệp (đã gộp định mức tự khai và mặc định của ngành). */
    @GetMapping("/reconciliation/norms")
    public EffectiveNorms norms() {
        return normService.effectiveNorms(TenantContext.organizationId());
    }
}
