package com.ecotrace.passport;

import com.ecotrace.passport.domain.Passport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PassportRepository extends JpaRepository<Passport, UUID> {
    List<Passport> findAllByOrganizationIdAndPeriodIdAndProductIdOrderByVersionNumberAsc(UUID organizationId,UUID periodId,UUID productId);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from Passport p where p.id=:id")
    Optional<Passport> lockById(@org.springframework.data.repository.query.Param("id") UUID id);

    List<Passport> findAllByOrganizationIdAndPeriodIdOrderByIssuedAtDesc(UUID organizationId, UUID periodId);

    Optional<Passport> findByPublicCode(String publicCode);
}

