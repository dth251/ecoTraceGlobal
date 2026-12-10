package com.ecotrace.passport;

import com.ecotrace.passport.domain.PassportMerkleSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface PassportMerkleSnapshotRepository extends JpaRepository<PassportMerkleSnapshot, UUID> {
    Optional<PassportMerkleSnapshot> findByPassportId(UUID passportId);
}
