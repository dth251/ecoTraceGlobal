package com.ecotrace.organization.domain;

import com.ecotrace.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Người dùng thuộc một doanh nghiệp — bảng app_user. */
@Entity
@Table(name = "app_user")
public class AppUser extends AuditableEntity {
    @Column(name="email_verified_at")
    private java.time.Instant emailVerifiedAt;
    @Column(name="credential_version",nullable=false)
    private long credentialVersion;

    public java.time.Instant getEmailVerifiedAt(){return emailVerifiedAt;}
    public long getCredentialVersion(){return credentialVersion;}
    public void verifyEmail(java.time.Instant now){if(emailVerifiedAt==null)emailVerifiedAt=now;}
    public void resetPassword(String encoded){passwordHash=encoded;credentialVersion++;}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "full_name", length = 255)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Role role;

    @Column(nullable = false)
    private boolean active = true;

    protected AppUser() {
    }

    public AppUser(Organization organization, String email, String passwordHash, String fullName, Role role) {
        this.organization = organization;
        this.email = email;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.role = role;
    }

    public Organization getOrganization() {
        return organization;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getFullName() {
        return fullName;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}

