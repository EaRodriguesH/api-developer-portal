package com.portfolio.devportal.service;

import com.portfolio.devportal.config.AppConfig;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "app.rate-limit.backend", havingValue = "memory")
public class InMemoryQuotaRateLimiter implements DistributedQuotaRateLimiter {

    private static final class Counters {
        long bucket;
        int rateCount;
        String month;
        int quotaCount;
    }

    private final ConcurrentHashMap<String, Counters> store = new ConcurrentHashMap<>();
    private final AppConfig.RateLimitProperties properties;
    private final Clock clock;

    public InMemoryQuotaRateLimiter(AppConfig.RateLimitProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public PermitDecision tryAcquire(String appCode, int rateLimitPerMin, int monthlyQuota, String billingMonth) {
        long windowSec = Math.max(1, properties.windowSeconds());
        long nowSec = clock.instant().getEpochSecond();
        long bucket = nowSec / windowSec;
        int retryAfter = (int) Math.max(1, windowSec - (nowSec % windowSec));

        Counters c = store.computeIfAbsent(appCode, k -> new Counters());
        synchronized (c) {
            if (c.bucket != bucket) {
                c.bucket = bucket;
                c.rateCount = 0;
            }
            if (!billingMonth.equals(c.month)) {
                c.month = billingMonth;
                c.quotaCount = 0;
            }
            if (c.quotaCount >= monthlyQuota) {
                return new PermitDecision(false, "MONTHLY_QUOTA_EXCEEDED", rateLimitPerMin,
                        Math.max(0, rateLimitPerMin - c.rateCount), retryAfter, monthlyQuota, 0);
            }
            if (c.rateCount >= rateLimitPerMin) {
                return new PermitDecision(false, "RATE_LIMIT_EXCEEDED", rateLimitPerMin,
                        0, retryAfter, monthlyQuota, Math.max(0, monthlyQuota - c.quotaCount));
            }
            c.rateCount++;
            c.quotaCount++;
            return new PermitDecision(true, null, rateLimitPerMin,
                    Math.max(0, rateLimitPerMin - c.rateCount), 0, monthlyQuota,
                    Math.max(0, monthlyQuota - c.quotaCount));
        }
    }
}
