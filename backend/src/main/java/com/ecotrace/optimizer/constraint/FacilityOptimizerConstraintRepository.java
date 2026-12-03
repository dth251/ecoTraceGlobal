package com.ecotrace.optimizer.constraint;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface FacilityOptimizerConstraintRepository extends JpaRepository<FacilityOptimizerConstraint, UUID> {

    Optional<FacilityOptimizerConstraint> findByFacilityId(UUID facilityId);
}
