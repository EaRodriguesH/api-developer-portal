package com.portfolio.devportal.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "developer_apps")
public class DeveloperAppEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "app_code", nullable = false, unique = true, length = 64)
    private String appCode;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(name = "owner_email", nullable = false, length = 160)
    private String ownerEmail;

    @Column(name = "plan_tier", nullable = false, length = 32)
    private String planTier;

    @Column(name = "rate_limit_per_min", nullable = false)
    private int rateLimitPerMin;

    @Column(name = "monthly_quota", nullable = false)
    private int monthlyQuota;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public DeveloperAppEntity() {}

    public DeveloperAppEntity(String appCode, String name, String ownerEmail, String planTier,
                              int rateLimitPerMin, int monthlyQuota, Instant now) {
        this.appCode = appCode;
        this.name = name;
        this.ownerEmail = ownerEmail;
        this.planTier = planTier;
        this.rateLimitPerMin = rateLimitPerMin;
        this.monthlyQuota = monthlyQuota;
        this.active = true;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public Long getId() { return id; }
    public String getAppCode() { return appCode; }
    public String getName() { return name; }
    public String getOwnerEmail() { return ownerEmail; }
    public String getPlanTier() { return planTier; }
    public int getRateLimitPerMin() { return rateLimitPerMin; }
    public int getMonthlyQuota() { return monthlyQuota; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
