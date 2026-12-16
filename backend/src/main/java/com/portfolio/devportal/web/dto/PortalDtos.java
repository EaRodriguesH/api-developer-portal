package com.portfolio.devportal.web.dto;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class PortalDtos {

    private PortalDtos() {}

    public record CreateAppRequest(
            @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String appCode,
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Email @Size(max = 160) String ownerEmail,
            @NotBlank @Pattern(regexp = "^(FREE|PRO|ENTERPRISE)$") String planTier,
            @NotNull @Min(1) @Max(100_000) Integer rateLimitPerMin,
            @NotNull @Min(1) @Max(10_000_000) Integer monthlyQuota
    ) {}

    public record AppResponse(
            Long id,
            String appCode,
            String name,
            String ownerEmail,
            String planTier,
            int rateLimitPerMin,
            int monthlyQuota,
            long currentMonthUsage,
            boolean active,
            Instant createdAt
    ) {}

    public record IssueKeyRequest(
            @NotBlank @Size(max = 120) String label
    ) {}

    public record RotateKeyRequest(
            @NotNull @Min(1) @Max(1440) Integer gracePeriodMinutes
    ) {}

    public record IssuedKeyResponse(
            String keyId,
            String appCode,
            String keyPrefix,
            String rawApiKey,
            String label,
            String status,
            Instant createdAt
    ) {}

    public record ApiKeySummaryResponse(
            String keyId,
            String keyPrefix,
            String label,
            String status,
            Instant graceExpiresAt,
            Instant revokedAt,
            Instant createdAt
    ) {}

    public record RotateKeyResponse(
            ApiKeySummaryResponse previousKey,
            IssuedKeyResponse newKey
    ) {}

    public record CreateWebhookRequest(
            @NotBlank @Size(max = 500) String targetUrl
    ) {}

    public record WebhookEndpointResponse(
            String endpointId,
            String targetUrl,
            String signingSecret,
            boolean active,
            Instant createdAt
    ) {}

    public record WebhookDeliveryResponse(
            String deliveryId,
            String eventType,
            String status,
            int attempts,
            Integer lastHttpStatus,
            String lastError,
            Instant nextAttemptAt,
            Instant deliveredAt,
            Instant createdAt
    ) {}

    public record UsageEventResponse(
            Long id,
            String keyId,
            String endpoint,
            int statusCode,
            int latencyMs,
            String billingMonth,
            Instant createdAt
    ) {}

    public record UsageSummaryResponse(
            String appCode,
            String billingMonth,
            long usedCalls,
            int monthlyQuota,
            long remainingQuota,
            List<UsageEventResponse> recentEvents
    ) {}
}
