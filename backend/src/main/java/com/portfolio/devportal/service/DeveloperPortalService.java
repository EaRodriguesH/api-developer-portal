package com.portfolio.devportal.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.portfolio.devportal.config.AppConfig;
import com.portfolio.devportal.domain.*;
import com.portfolio.devportal.repository.*;
import com.portfolio.devportal.web.dto.PortalDtos.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Service
public class DeveloperPortalService {

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM").withZone(ZoneOffset.UTC);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final DeveloperAppRepository appRepository;
    private final ApiKeyRepository keyRepository;
    private final UsageEventRepository usageRepository;
    private final WebhookEndpointRepository webhookEndpointRepository;
    private final WebhookDeliveryRepository webhookDeliveryRepository;
    private final DistributedQuotaRateLimiter rateLimiter;
    private final AppConfig.RateLimitProperties rateLimitProperties;
    private final AppConfig.WebhookProperties webhookProperties;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final ConcurrentHashMap<String, Boolean> emittedLimitAlerts = new ConcurrentHashMap<>();

    public DeveloperPortalService(DeveloperAppRepository appRepository,
                                  ApiKeyRepository keyRepository,
                                  UsageEventRepository usageRepository,
                                  WebhookEndpointRepository webhookEndpointRepository,
                                  WebhookDeliveryRepository webhookDeliveryRepository,
                                  DistributedQuotaRateLimiter rateLimiter,
                                  AppConfig.RateLimitProperties rateLimitProperties,
                                  AppConfig.WebhookProperties webhookProperties,
                                  ObjectMapper objectMapper,
                                  Clock clock) {
        this.appRepository = appRepository;
        this.keyRepository = keyRepository;
        this.usageRepository = usageRepository;
        this.webhookEndpointRepository = webhookEndpointRepository;
        this.webhookDeliveryRepository = webhookDeliveryRepository;
        this.rateLimiter = rateLimiter;
        this.rateLimitProperties = rateLimitProperties;
        this.webhookProperties = webhookProperties;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public AppResponse createApp(CreateAppRequest req) {
        String code = req.appCode().trim().toUpperCase(Locale.ROOT);
        if (appRepository.findByAppCodeIgnoreCase(code).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "Duplicate App", "App code already exists: " + code);
        }
        Instant now = clock.instant();
        DeveloperAppEntity saved = appRepository.saveAndFlush(new DeveloperAppEntity(
                code, req.name().trim(), req.ownerEmail().trim().toLowerCase(Locale.ROOT),
                req.planTier(), req.rateLimitPerMin(), req.monthlyQuota(), now
        ));
        return toAppResponse(saved, 0L);
    }

    @Transactional(readOnly = true)
    public List<AppResponse> listApps() {
        String month = currentBillingMonth();
        return appRepository.findAll().stream()
                .sorted(Comparator.comparing(DeveloperAppEntity::getId))
                .map(a -> toAppResponse(a, usageRepository.countByAppIdAndBillingMonthAndStatusCodeLessThan(a.getId(), month, 400)))
                .toList();
    }

    @Transactional
    public IssuedKeyResponse issueKey(String appCode, IssueKeyRequest req) {
        DeveloperAppEntity app = findAppOrThrow(appCode);
        Instant now = clock.instant();
        GeneratedKey gen = generateApiKey();
        ApiKeyEntity entity = keyRepository.saveAndFlush(new ApiKeyEntity(
                gen.keyId(), app.getId(), gen.prefix(), gen.hash(), req.label().trim(), now
        ));
        enqueueWebhooks(app, "api_key.issued", Map.of(
                "appCode", app.getAppCode(), "keyId", entity.getKeyId(), "keyPrefix", entity.getKeyPrefix()
        ), now);
        return new IssuedKeyResponse(entity.getKeyId(), app.getAppCode(), entity.getKeyPrefix(),
                gen.rawKey(), entity.getLabel(), entity.getStatus(), entity.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<ApiKeySummaryResponse> listKeys(String appCode) {
        DeveloperAppEntity app = findAppOrThrow(appCode);
        return keyRepository.findByAppIdOrderByCreatedAtDescIdDesc(app.getId()).stream()
                .map(DeveloperPortalService::toKeySummary)
                .toList();
    }

    @Transactional
    public RotateKeyResponse rotateKey(String keyId, RotateKeyRequest req) {
        ApiKeyEntity existing = keyRepository.findByKeyIdForUpdate(keyId.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "API Key Not Found", "Unknown keyId: " + keyId));
        if (!"ACTIVE".equals(existing.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "Key Not Active",
                    "Only ACTIVE keys can be rotated; current status is " + existing.getStatus());
        }
        DeveloperAppEntity app = appRepository.findById(existing.getAppId()).orElseThrow();
        Instant now = clock.instant();
        Instant graceExpires = now.plusSeconds(req.gracePeriodMinutes() * 60L);
        existing.markRotating(graceExpires);
        keyRepository.saveAndFlush(existing);

        GeneratedKey gen = generateApiKey();
        ApiKeyEntity replacement = keyRepository.saveAndFlush(new ApiKeyEntity(
                gen.keyId(), app.getId(), gen.prefix(), gen.hash(), existing.getLabel() + " (rotated)", now
        ));
        enqueueWebhooks(app, "api_key.rotated", Map.of(
                "appCode", app.getAppCode(),
                "previousKeyId", existing.getKeyId(),
                "newKeyId", replacement.getKeyId(),
                "graceExpiresAt", graceExpires.toString()
        ), now);
        return new RotateKeyResponse(
                toKeySummary(existing),
                new IssuedKeyResponse(replacement.getKeyId(), app.getAppCode(), replacement.getKeyPrefix(),
                        gen.rawKey(), replacement.getLabel(), replacement.getStatus(), replacement.getCreatedAt())
        );
    }

    @Transactional
    public ApiKeySummaryResponse revokeKey(String keyId) {
        ApiKeyEntity existing = keyRepository.findByKeyIdForUpdate(keyId.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "API Key Not Found", "Unknown keyId: " + keyId));
        if ("REVOKED".equals(existing.getStatus())) {
            return toKeySummary(existing);
        }
        Instant now = clock.instant();
        existing.revoke(now);
        keyRepository.saveAndFlush(existing);
        appRepository.findById(existing.getAppId()).ifPresent(app ->
                enqueueWebhooks(app, "api_key.revoked", Map.of(
                        "appCode", app.getAppCode(), "keyId", existing.getKeyId()
                ), now));
        return toKeySummary(existing);
    }

    public record GatewayOutcome(
            int httpStatus,
            String appCode,
            String keyId,
            DistributedQuotaRateLimiter.PermitDecision permit,
            String message
    ) {}

    @Transactional
    public GatewayOutcome executeMeteredGatewayCall(String rawApiKey, String endpointName) {
        long startNanos = System.nanoTime();
        if (rawApiKey == null || rawApiKey.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "API Key Required", "Provide a valid X-API-Key header");
        }
        String hash = sha256Hex(rawApiKey.trim());
        ApiKeyEntity key = keyRepository.findByKeyHash(hash)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid API Key", "API key not recognized"));
        Instant now = clock.instant();
        if (!key.isUsableAt(now)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "API Key Inactive", "API key is revoked or grace period expired");
        }
        DeveloperAppEntity app = appRepository.findById(key.getAppId())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "App Not Found", "Parent app not found"));
        if (!app.isActive()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "App Suspended", "Developer app is suspended");
        }

        String month = currentBillingMonth();
        DistributedQuotaRateLimiter.PermitDecision permit = rateLimiter.tryAcquire(
                app.getAppCode(), app.getRateLimitPerMin(), app.getMonthlyQuota(), month
        );

        int statusCode = permit.allowed() ? 200 : 429;
        int latencyMs = (int) Math.max(0L, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos));
        usageRepository.save(new UsageEventEntity(
                app.getId(), key.getKeyId(), endpointName, statusCode, latencyMs, month, now
        ));

        if (!permit.allowed()) {
            boolean isQuota = "MONTHLY_QUOTA_EXCEEDED".equals(permit.rejectReason());
            String eventType = isQuota ? "quota.exceeded" : "rate_limit.exceeded";
            Instant dedupSince;
            String dedupKey;
            if (isQuota) {
                dedupSince = now.atZone(ZoneOffset.UTC).withDayOfMonth(1).truncatedTo(ChronoUnit.DAYS).toInstant();
                dedupKey = app.getId() + ":" + eventType + ":" + month;
            } else {
                long windowSec = Math.max(1L, rateLimitProperties.windowSeconds());
                long bucket = now.getEpochSecond() / windowSec;
                dedupSince = Instant.ofEpochSecond(bucket * windowSec);
                dedupKey = app.getId() + ":" + eventType + ":" + bucket;
            }
            if (shouldEmitLimitAlert(app.getId(), eventType, dedupSince, dedupKey)) {
                enqueueWebhooks(app, eventType,
                        Map.of("appCode", app.getAppCode(), "keyId", key.getKeyId(), "reason", permit.rejectReason()), now);
            }
            return new GatewayOutcome(429, app.getAppCode(), key.getKeyId(), permit, permit.rejectReason());
        }
        return new GatewayOutcome(200, app.getAppCode(), key.getKeyId(), permit, "OK");
    }

    private boolean shouldEmitLimitAlert(Long appId, String eventType, Instant dedupSince, String dedupKey) {
        if (emittedLimitAlerts.size() > 10_000) {
            emittedLimitAlerts.clear();
        }
        if (emittedLimitAlerts.putIfAbsent(dedupKey, Boolean.TRUE) != null) {
            return false;
        }
        return !webhookDeliveryRepository.existsByAppIdAndEventTypeAndCreatedAtGreaterThanEqual(appId, eventType, dedupSince);
    }

    @Transactional(readOnly = true)
    public UsageSummaryResponse getUsage(String appCode) {
        DeveloperAppEntity app = findAppOrThrow(appCode);
        String month = currentBillingMonth();
        long used = usageRepository.countByAppIdAndBillingMonthAndStatusCodeLessThan(app.getId(), month, 400);
        List<UsageEventResponse> recent = usageRepository.findTop50ByAppIdOrderByCreatedAtDescIdDesc(app.getId()).stream()
                .map(u -> new UsageEventResponse(u.getId(), u.getKeyId(), u.getEndpoint(),
                        u.getStatusCode(), u.getLatencyMs(), u.getBillingMonth(), u.getCreatedAt()))
                .toList();
        return new UsageSummaryResponse(app.getAppCode(), month, used, app.getMonthlyQuota(),
                Math.max(0, app.getMonthlyQuota() - used), recent);
    }

    @Transactional
    public WebhookEndpointResponse registerWebhook(String appCode, CreateWebhookRequest req) {
        DeveloperAppEntity app = findAppOrThrow(appCode);
        String targetUrl = validateWebhookUrl(req.targetUrl().trim());
        String secret = "whsec_" + randomHex(24);
        String epId = "WH-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        WebhookEndpointEntity saved = webhookEndpointRepository.saveAndFlush(
                new WebhookEndpointEntity(epId, app.getId(), targetUrl, secret, clock.instant())
        );
        return new WebhookEndpointResponse(saved.getEndpointId(), saved.getTargetUrl(),
                saved.getSigningSecret(), saved.isActive(), saved.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<WebhookEndpointResponse> listWebhooks(String appCode) {
        DeveloperAppEntity app = findAppOrThrow(appCode);
        return webhookEndpointRepository.findByAppIdOrderByCreatedAtDesc(app.getId()).stream()
                .map(w -> new WebhookEndpointResponse(w.getEndpointId(), w.getTargetUrl(),
                        "whsec_****" + w.getSigningSecret().substring(Math.max(0, w.getSigningSecret().length() - 4)),
                        w.isActive(), w.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<WebhookDeliveryResponse> listDeliveries(String appCode) {
        DeveloperAppEntity app = findAppOrThrow(appCode);
        return webhookDeliveryRepository.findTop50ByAppIdOrderByCreatedAtDescIdDesc(app.getId()).stream()
                .map(d -> new WebhookDeliveryResponse(d.getDeliveryId(), d.getEventType(), d.getStatus(),
                        d.getAttempts(), d.getLastHttpStatus(), d.getLastError(),
                        d.getNextAttemptAt(), d.getDeliveredAt(), d.getCreatedAt()))
                .toList();
    }

    private void enqueueWebhooks(DeveloperAppEntity app, String eventType, Map<String, Object> data, Instant now) {
        List<WebhookEndpointEntity> endpoints = webhookEndpointRepository.findByAppIdAndActiveTrue(app.getId());
        if (endpoints.isEmpty()) return;
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventType", eventType);
        envelope.put("timestamp", now.toString());
        envelope.put("data", data);
        String payload = toJson(envelope);
        for (WebhookEndpointEntity ep : endpoints) {
            String delId = "DLV-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
            webhookDeliveryRepository.save(new WebhookDeliveryEntity(delId, ep.getId(), app.getId(), eventType, payload, now));
        }
    }

    private String validateWebhookUrl(String url) {
        return WebhookUrlValidator.validate(url, webhookProperties.allowLoopbackTargets());
    }

    private DeveloperAppEntity findAppOrThrow(String appCode) {
        return appRepository.findByAppCodeIgnoreCase(appCode.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "App Not Found", "Unknown appCode: " + appCode));
    }

    private String currentBillingMonth() {
        return MONTH_FMT.format(clock.instant());
    }

    private record GeneratedKey(String keyId, String prefix, String rawKey, String hash) {}

    private static GeneratedKey generateApiKey() {
        String keyId = "KEY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String randomPart = randomHex(24);
        String rawKey = "dpk_live_" + randomPart;
        String prefix = rawKey.substring(0, 16);
        return new GeneratedKey(keyId, prefix, rawKey, sha256Hex(rawKey));
    }

    private static String randomHex(int bytes) {
        byte[] buf = new byte[bytes];
        SECURE_RANDOM.nextBytes(buf);
        return HexFormat.of().formatHex(buf);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{}";
        }
    }

    private static AppResponse toAppResponse(DeveloperAppEntity a, long usage) {
        return new AppResponse(a.getId(), a.getAppCode(), a.getName(), a.getOwnerEmail(), a.getPlanTier(),
                a.getRateLimitPerMin(), a.getMonthlyQuota(), usage, a.isActive(), a.getCreatedAt());
    }

    private static ApiKeySummaryResponse toKeySummary(ApiKeyEntity k) {
        return new ApiKeySummaryResponse(k.getKeyId(), k.getKeyPrefix(), k.getLabel(),
                k.getStatus(), k.getGraceExpiresAt(), k.getRevokedAt(), k.getCreatedAt());
    }
}
