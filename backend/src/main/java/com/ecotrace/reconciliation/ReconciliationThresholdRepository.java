package com.ecotrace.reconciliation;

import com.ecotrace.reconciliation.domain.ReconciliationThreshold;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ReconciliationThresholdRepository extends JpaRepository<ReconciliationThreshold, UUID> {

    List<ReconciliationThreshold> findAllByIndustryCodeIn(Collection<String> industryCodes);
}
