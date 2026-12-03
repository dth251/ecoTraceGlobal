package com.ecotrace.optimizer.constraint;

import com.ecotrace.common.audit.AuditService;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.optimizer.constraint.OptimizerConstraintDtos.OptimizerConstraintDto;
import com.ecotrace.optimizer.constraint.OptimizerConstraintDtos.UpdateOptimizerConstraintRequest;
import com.ecotrace.organization.service.OrganizationService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** Đọc và lưu ràng buộc của nhà máy thuộc doanh nghiệp đang đăng nhập (D2). */
@Service
public class OptimizerConstraintService {

    private final FacilityOptimizerConstraintRepository constraints;
    private final OrganizationService organizations;
    private final AuditService audit;

    public OptimizerConstraintService(FacilityOptimizerConstraintRepository constraints,
                                      OrganizationService organizations, AuditService audit) {
        this.constraints = constraints;
        this.organizations = organizations;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public OptimizerConstraintDto get(UUID facilityId) {
        organizations.requireFacility(facilityId);
        return constraints.findByFacilityId(facilityId).map(OptimizerConstraintDto::from)
                .orElse(OptimizerConstraintDto.empty(facilityId));
    }

    @Transactional
    public OptimizerConstraintDto update(UUID facilityId, UpdateOptimizerConstraintRequest req) {
        organizations.requireFacility(facilityId);
        if ((req.targetReductionPct() == null) != (req.targetYear() == null)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INCOMPLETE_TARGET",
                    "Reduction target needs both a percentage and a target year");
        }
        FacilityOptimizerConstraint c = constraints.findByFacilityId(facilityId)
                .orElseGet(() -> new FacilityOptimizerConstraint(facilityId));
        OptimizerConstraintDto before = c.getId() != null ? OptimizerConstraintDto.from(c) : null;
        c.update(req.roofAreaM2(), req.budgetVnd(), req.targetReductionPct(), req.targetYear(), req.note());
        c = constraints.save(c);
        OptimizerConstraintDto after = OptimizerConstraintDto.from(c);
        audit.record(before == null ? AuditService.CREATE : AuditService.UPDATE, "facility_optimizer_constraint",
                c.getId(), before, after);
        return after;
    }
}
