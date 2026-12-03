package com.ecotrace.organization.repository;

import com.ecotrace.organization.domain.OrgNormOverride;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OrgNormOverrideRepository extends JpaRepository<OrgNormOverride, UUID> {

    List<OrgNormOverride> findAllByOrganizationId(UUID organizationId);
}
