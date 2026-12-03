package com.ecotrace.optimizer.constraint;

import com.ecotrace.optimizer.constraint.OptimizerConstraintDtos.OptimizerConstraintDto;
import com.ecotrace.optimizer.constraint.OptimizerConstraintDtos.UpdateOptimizerConstraintRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** D2 – Ràng buộc của nhà máy (diện tích mái, ngân sách, mục tiêu giảm) cho trang Optimizer. */
@Tag(name = "Optimizer")
@RestController
public class OptimizerConstraintController {

    private final OptimizerConstraintService service;

    public OptimizerConstraintController(OptimizerConstraintService service) {
        this.service = service;
    }

    @GetMapping("/facilities/{id}/optimizer-constraints")
    public OptimizerConstraintDto get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/facilities/{id}/optimizer-constraints")
    @PreAuthorize("hasAnyRole('OWNER','EDITOR')")
    public OptimizerConstraintDto update(@PathVariable UUID id, @Valid @RequestBody UpdateOptimizerConstraintRequest req) {
        return service.update(id, req);
    }
}
