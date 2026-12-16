package com.portfolio.devportal.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "api_keys")
public class ApiKeyEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "key_id", nullable = false, unique = true, length = 64)
    private String keyId;

    @Column(name = "app_id", nullable = false)
    private Long appId;

    @Column(name = "key_prefix", nullable = false, length = 24)
    private String keyPrefix;

    @Column(name = "key_hash", nullable = false, unique = true, length = 64)
    private String keyHash;

    @Column(nullable = false, length = 120)
    private String label;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(name = "grace_expires_at")
    private Instant graceExpiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public ApiKeyEntity() {}

    public ApiKeyEntity(String keyId, Long appId, String keyPrefix, String keyHash, String label, Instant now) {
        this.keyId = keyId;
        this.appId = appId;
        this.keyPrefix = keyPrefix;
        this.keyHash = keyHash;
        this.label = label;
        this.status = "ACTIVE";
        this.createdAt = now;
    }

    public Long getId() { return id; }
    public String getKeyId() { return keyId; }
    public Long getAppId() { return appId; }
    public String getKeyPrefix() { return keyPrefix; }
    public String getKeyHash() { return keyHash; }
    public String getLabel() { return label; }
    public String getStatus() { return status; }
    public Instant getGraceExpiresAt() { return graceExpiresAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public Instant getCreatedAt() { return createdAt; }

    public boolean isUsableAt(Instant now) {
        if ("ACTIVE".equals(status)) return true;
        if ("ROTATING".equals(status) && graceExpiresAt != null && now.isBefore(graceExpiresAt)) return true;
        return false;
    }

    public void markRotating(Instant graceExpiresAt) {
        this.status = "ROTATING";
        this.graceExpiresAt = graceExpiresAt;
    }

    public void revoke(Instant now) {
        this.status = "REVOKED";
        this.revokedAt = now;
    }
}
