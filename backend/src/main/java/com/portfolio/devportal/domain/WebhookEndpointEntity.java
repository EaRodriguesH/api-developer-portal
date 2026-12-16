package com.portfolio.devportal.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "webhook_endpoints")
public class WebhookEndpointEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "endpoint_id", nullable = false, unique = true, length = 64)
    private String endpointId;

    @Column(name = "app_id", nullable = false)
    private Long appId;

    @Column(name = "target_url", nullable = false, length = 500)
    private String targetUrl;

    @Column(name = "signing_secret", nullable = false, length = 128)
    private String signingSecret;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public WebhookEndpointEntity() {}

    public WebhookEndpointEntity(String endpointId, Long appId, String targetUrl, String signingSecret, Instant createdAt) {
        this.endpointId = endpointId;
        this.appId = appId;
        this.targetUrl = targetUrl;
        this.signingSecret = signingSecret;
        this.active = true;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public String getEndpointId() { return endpointId; }
    public Long getAppId() { return appId; }
    public String getTargetUrl() { return targetUrl; }
    public String getSigningSecret() { return signingSecret; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }
}
