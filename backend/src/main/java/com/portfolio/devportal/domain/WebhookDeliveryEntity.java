package com.portfolio.devportal.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "webhook_deliveries")
public class WebhookDeliveryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "delivery_id", nullable = false, unique = true, length = 64)
    private String deliveryId;

    @Column(name = "endpoint_id", nullable = false)
    private Long endpointId;

    @Column(name = "app_id", nullable = false)
    private Long appId;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Column(name = "payload_json", nullable = false, columnDefinition = "TEXT")
    private String payloadJson;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_http_status")
    private Integer lastHttpStatus;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public WebhookDeliveryEntity() {}

    public WebhookDeliveryEntity(String deliveryId, Long endpointId, Long appId, String eventType,
                                 String payloadJson, Instant now) {
        this.deliveryId = deliveryId;
        this.endpointId = endpointId;
        this.appId = appId;
        this.eventType = eventType;
        this.payloadJson = payloadJson;
        this.status = "PENDING";
        this.attempts = 0;
        this.nextAttemptAt = now;
        this.createdAt = now;
    }

    public Long getId() { return id; }
    public String getDeliveryId() { return deliveryId; }
    public Long getEndpointId() { return endpointId; }
    public Long getAppId() { return appId; }
    public String getEventType() { return eventType; }
    public String getPayloadJson() { return payloadJson; }
    public String getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Integer getLastHttpStatus() { return lastHttpStatus; }
    public String getLastError() { return lastError; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public Instant getCreatedAt() { return createdAt; }

    public void markInProgress(Instant leaseUntil) {
        this.status = "IN_PROGRESS";
        this.nextAttemptAt = leaseUntil;
    }

    public void markDelivered(int httpStatus, Instant now) {
        this.status = "DELIVERED";
        this.attempts++;
        this.lastHttpStatus = httpStatus;
        this.lastError = null;
        this.deliveredAt = now;
    }

    public void markFailed(Integer httpStatus, String error, int maxAttempts, Instant now) {
        this.attempts++;
        this.lastHttpStatus = httpStatus;
        this.lastError = error == null ? "Delivery failed" : (error.length() > 490 ? error.substring(0, 490) : error);
        if (this.attempts >= maxAttempts) {
            this.status = "DEAD_LETTER";
        } else {
            this.status = "PENDING";
            long backoffSec = (long) Math.pow(2, this.attempts) * 2L;
            this.nextAttemptAt = now.plusSeconds(backoffSec);
        }
    }

    public void requeue(Instant now) {
        this.status = "PENDING";
        this.attempts = 0;
        this.lastError = null;
        this.nextAttemptAt = now;
    }
}
