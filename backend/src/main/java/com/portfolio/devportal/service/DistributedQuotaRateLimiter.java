package com.portfolio.devportal.service;

public interface DistributedQuotaRateLimiter {

    record PermitDecision(
            boolean allowed,
            String rejectReason,
            int rateLimitPerMin,
            int rateRemaining,
            int retryAfterSeconds,
            int monthlyQuota,
            int monthlyRemaining
    ) {}

    PermitDecision tryAcquire(String appCode, int rateLimitPerMin, int monthlyQuota, String billingMonth);
}
