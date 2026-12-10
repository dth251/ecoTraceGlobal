package com.ecotrace.passport.domain;

import com.ecotrace.common.domain.BaseEntity;
import com.ecotrace.passport.MerkleTree;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.Immutable;
import org.hibernate.type.SqlTypes;
import java.util.UUID;

/** Issuance-time snapshot, independent of subsequent document changes. */
@Entity @Immutable
@Table(name = "passport_merkle_snapshot")
public class PassportMerkleSnapshot extends BaseEntity {
    @Column(nullable = false, unique = true) private UUID passportId;
    @Column(nullable = false) private UUID organizationId;
    @Column(nullable = false) private UUID periodId;
    @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false) private MerkleTree.Tree tree;
    protected PassportMerkleSnapshot() { }
    public PassportMerkleSnapshot(UUID passportId, UUID organizationId, UUID periodId, MerkleTree.Tree tree) {
        this.passportId = passportId; this.organizationId = organizationId; this.periodId = periodId; this.tree = tree;
    }
    public UUID getPassportId() { return passportId; }
    public UUID getOrganizationId() { return organizationId; }
    public UUID getPeriodId() { return periodId; }
    public MerkleTree.Tree getTree() { return tree; }
}
