package com.ecotrace.reconciliation;

import com.ecotrace.organization.domain.Industry;
import com.ecotrace.reconciliation.domain.IndustryNorm;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface IndustryNormRepository extends JpaRepository<IndustryNorm, UUID> {

    List<IndustryNorm> findAllByIndustry(Industry industry);
}
