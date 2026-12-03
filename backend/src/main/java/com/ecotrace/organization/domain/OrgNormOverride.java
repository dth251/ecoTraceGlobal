package com.ecotrace.organization.domain;

import com.ecotrace.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Định mức doanh nghiệp tự khai (B1) — bảng org_norm_override. Ưu tiên hơn định mức mặc định của ngành. */
@Entity
@Table(name = "org_norm_override")
public class OrgNormOverride extends AuditableEntity {

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 48)
    private NormMetric metric;

    @Column(nullable = false, precision = 18, scale = 6)
    private BigDecimal value;

    @Column
    private String note;

    protected OrgNormOverride() {
    }

    public OrgNormOverride(UUID organizationId, NormMetric metric, BigDecimal value, String note) {
        this.organizationId = organizationId;
        this.metric = metric;
        this.value = value;
        this.note = note;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public NormMetric getMetric() {
        return metric;
    }

    public BigDecimal getValue() {
        return value;
    }

    public String getNote() {
        return note;
    }

    public void update(BigDecimal value, String note) {
        this.value = value;
        this.note = note;
    }
}
