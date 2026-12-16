package com.portfolio.devportal.service;

import com.portfolio.devportal.config.AppConfig;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;

/**
 * Atomic Redis Lua rate limiter + monthly quota enforcer (no race conditions across multiple API instances).
 */
@Component
@ConditionalOnProperty(name = "app.rate-limit.backend", havingValue = "redis", matchIfMissing = true)
public class RedisQuotaRateLimiter implements DistributedQuotaRateLimiter {

    // Returns {allowed (1|0), reasonCode (0=ok,1=rate,2=quota), rateCount, rateTtl, quotaCount}
    private static final String LUA_SCRIPT = """
            local rateKey = KEYS[1]
            local quotaKey = KEYS[2]
            local rateLimit = tonumber(ARGV[1])
            local windowSec = tonumber(ARGV[2])
            local monthlyQuota = tonumber(ARGV[3])
            local quotaTtl = tonumber(ARGV[4])

            local currentRate = tonumber(redis.call('GET', rateKey) or '0')
            local currentQuota = tonumber(redis.call('GET', quotaKey) or '0')

            if currentQuota >= monthlyQuota then
              return {0, 2, currentRate, redis.call('TTL', rateKey), currentQuota}
            end
            if currentRate >= rateLimit then
              local ttl = redis.call('TTL', rateKey)
              if ttl < 1 then ttl = windowSec end
              return {0, 1, currentRate, ttl, currentQuota}
            end

            local newRate = redis.call('INCR', rateKey)
            if newRate == 1 then
              redis.call('EXPIRE', rateKey, windowSec)
            end
            local newQuota = redis.call('INCR', quotaKey)
            if newQuota == 1 then
              redis.call('EXPIRE', quotaKey, quotaTtl)
            end
            local ttl = redis.call('TTL', rateKey)
            if ttl < 1 then ttl = windowSec end
            return {1, 0, newRate, ttl, newQuota}
            """;

    private final StringRedisTemplate redisTemplate;
    private final AppConfig.RateLimitProperties properties;
    private final DefaultRedisScript<List> script;
    private final Clock clock;

    public RedisQuotaRateLimiter(StringRedisTemplate redisTemplate, AppConfig.RateLimitProperties properties, Clock clock) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.clock = clock;
        this.script = new DefaultRedisScript<>(LUA_SCRIPT, List.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public PermitDecision tryAcquire(String appCode, int rateLimitPerMin, int monthlyQuota, String billingMonth) {
        long windowSec = Math.max(1, properties.windowSeconds());
        long bucket = clock.instant().getEpochSecond() / windowSec;
        String rateKey = "devportal:rl:" + appCode + ":" + bucket;
        String quotaKey = "devportal:quota:" + appCode + ":" + billingMonth;
        long quotaTtl = 35L * 24 * 3600;

        List<Long> res = (List<Long>) redisTemplate.execute(
                script,
                List.of(rateKey, quotaKey),
                String.valueOf(rateLimitPerMin),
                String.valueOf(windowSec),
                String.valueOf(monthlyQuota),
                String.valueOf(quotaTtl)
        );

        if (res == null || res.size() < 5) {
            throw new IllegalStateException("Unexpected Redis Lua rate limiter response");
        }
        boolean allowed = res.get(0) == 1L;
        long reasonCode = res.get(1);
        int rateUsed = res.get(2).intValue();
        int retryAfter = Math.max(1, res.get(3).intValue());
        int quotaUsed = res.get(4).intValue();

        String reason = allowed ? null : (reasonCode == 2L ? "MONTHLY_QUOTA_EXCEEDED" : "RATE_LIMIT_EXCEEDED");
        return new PermitDecision(
                allowed,
                reason,
                rateLimitPerMin,
                Math.max(0, rateLimitPerMin - rateUsed),
                allowed ? 0 : retryAfter,
                monthlyQuota,
                Math.max(0, monthlyQuota - quotaUsed)
        );
    }
}
