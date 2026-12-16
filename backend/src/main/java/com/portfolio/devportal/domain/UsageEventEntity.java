package com.portfolio.devportal.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "usage_events")
public class UsageEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "app_id", nullable = false)
    private Long appId;

    @Column(name = "key_id", nullable = false, length = 64)
    private String keyId;

    @Column(nullable = false, length = 160)
    private String endpoint;

    @Column(name = "status_code", nullable = false)
    private int statusCode;

    @Column(name = "latency_ms", nullable = false)
    private int latencyMs;

    @Column(name = "billing_month", nullable = false, length = 7)
    private String billingMonth;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public UsageEventEntity() {}

    public UsageEventEntity(Long appId, String keyId, String endpoint, int statusCode,
                            int latencyMs, String billingMonth, Instant createdAt) {
        this.appId = appId;
        this.keyId = keyId;
        this.endpoint = endpoint;
        this.statusCode = statusCode;
        this.latencyMs = latencyMs;
        this.billingMonth = billingMonth;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public Long getAppId() { return appId; }
    public String getKeyId() { return keyId; }
    public String getEndpoint() { return endpoint; }
    public int getStatusCode() { return statusCode; }
    public int getLatencyMs() { return latencyMs; }
    public String getBillingMonth() { return billingMonth; }
    public Instant getCreatedAt() { return createdAt; }
}
