package com.portfolio.devportal;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test executed against real PostgreSQL 16 + Redis 7 (without Testcontainers).
 */
@SpringBootTest(properties = {
        "app.security.admin-key=pg-redis-it-admin-key-1234567890",
        "app.rate-limit.backend=redis",
        "app.webhooks.dispatcher-enabled=false"
})
@AutoConfigureMockMvc
class DeveloperPortalRedisPostgresIT {

    private static final String ADMIN_KEY = "pg-redis-it-admin-key-1234567890";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void enforcesAtomicDistributedRedisRateLimitUnderConcurrency() throws Exception {
        String sfx = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String appCode = "REDIS-APP-" + sfx;

        mockMvc.perform(post("/api/v1/portal/apps")
                        .header("X-Admin-Key", ADMIN_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"appCode":"%s","name":"Redis Stress App","ownerEmail":"redis@partner.io",
                                 "planTier":"ENTERPRISE","rateLimitPerMin":5,"monthlyQuota":100}
                                """.formatted(appCode)))
                .andExpect(status().isCreated());

        MvcResult keyRes = mockMvc.perform(post("/api/v1/portal/apps/" + appCode + "/keys")
                        .header("X-Admin-Key", ADMIN_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"label":"Redis test key"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String rawKey = objectMapper.readTree(keyRes.getResponse().getContentAsString()).get("rawApiKey").asText();

        // 15 concurrent threads hitting Redis Lua rate limiter with limit=5 -> EXACTLY 5x200 + 10x429
        int threads = 15;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch fire = new CountDownLatch(1);
        AtomicInteger okCount = new AtomicInteger();
        AtomicInteger throttledCount = new AtomicInteger();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    fire.await(5, TimeUnit.SECONDS);
                    int st = mockMvc.perform(get("/api/v1/gateway/data/invoices").header("X-API-Key", rawKey))
                            .andReturn().getResponse().getStatus();
                    if (st == 200) okCount.incrementAndGet();
                    else if (st == 429) throttledCount.incrementAndGet();
                    else throw new AssertionError("Unexpected status: " + st);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }
        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        fire.countDown();
        for (Future<?> f : futures) f.get(20, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(okCount.get()).isEqualTo(5);
        assertThat(throttledCount.get()).isEqualTo(10);
    }
}
