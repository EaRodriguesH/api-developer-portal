package com.portfolio.devportal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.portfolio.devportal.service.WebhookDispatcherService;
import com.portfolio.devportal.service.WebhookSigner;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DeveloperPortalApiTest {

    private static final String ADMIN_KEY = "test-portal-admin-key-1234567890";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WebhookDispatcherService dispatcher;

    @Test
    void enforcesAdminAuthIncludingEncodedPaths() throws Exception {
        mockMvc.perform(get("/api/v1/portal/apps")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URI.create("/%61pi/v1/portal/apps"))).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URI.create("/api;x=1/v1/portal/apps"))).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void fullKeyLifecycleRotationGraceRateLimitQuotaMeteringAndSignedWebhook() throws Exception {
        String sfx = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String appCode = "APP-" + sfx;

        // Local loopback HTTP receiver for HMAC-signed webhook verification
        AtomicReference<String> receivedBody = new AtomicReference<>();
        AtomicReference<String> receivedSig = new AtomicReference<>();
        HttpServer receiver = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        receiver.createContext("/hook", exchange -> {
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            receivedSig.set(exchange.getRequestHeaders().getFirst("X-Portal-Signature"));
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        receiver.start();

        try {
            // 1) Create app with rateLimitPerMin=3, monthlyQuota=10
            mockMvc.perform(post("/api/v1/portal/apps")
                            .header("X-Admin-Key", ADMIN_KEY)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"appCode":"%s","name":"Partner App","ownerEmail":"dev@partner.io",
                                     "planTier":"PRO","rateLimitPerMin":3,"monthlyQuota":10}
                                    """.formatted(appCode)))
                    .andExpect(status().isCreated());

            // 2) Register webhook endpoint
            String hookUrl = "http://127.0.0.1:" + receiver.getAddress().getPort() + "/hook";
            MvcResult whRes = mockMvc.perform(post("/api/v1/portal/apps/" + appCode + "/webhooks")
                            .header("X-Admin-Key", ADMIN_KEY)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"targetUrl":"%s"}
                                    """.formatted(hookUrl)))
                    .andExpect(status().isCreated())
                    .andReturn();
            String signingSecret = objectMapper.readTree(whRes.getResponse().getContentAsString()).get("signingSecret").asText();

            // 3) Issue API key
            MvcResult keyRes = mockMvc.perform(post("/api/v1/portal/apps/" + appCode + "/keys")
                            .header("X-Admin-Key", ADMIN_KEY)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"label":"Primary prod key"}
                                    """))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.rawApiKey").isNotEmpty())
                    .andReturn();
            JsonNode keyJson = objectMapper.readTree(keyRes.getResponse().getContentAsString());
            String keyId = keyJson.get("keyId").asText();
            String rawKey1 = keyJson.get("rawApiKey").asText();

            // 4) Rotate key with 60 min grace period -> BOTH old key and new key work during grace!
            MvcResult rotRes = mockMvc.perform(post("/api/v1/portal/keys/" + keyId + "/rotate")
                            .header("X-Admin-Key", ADMIN_KEY)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"gracePeriodMinutes":60}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.previousKey.status").value("ROTATING"))
                    .andExpect(jsonPath("$.newKey.status").value("ACTIVE"))
                    .andReturn();
            String rawKey2 = objectMapper.readTree(rotRes.getResponse().getContentAsString())
                    .get("newKey").get("rawApiKey").asText();

            // 5) Metered calls: 1 with old rotating key, 2 with new key -> 3x200; 4th -> 429 with Retry-After!
            mockMvc.perform(get("/api/v1/gateway/data/orders").header("X-API-Key", rawKey1))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-RateLimit-Remaining", "2"));
            mockMvc.perform(get("/api/v1/gateway/data/orders").header("X-API-Key", rawKey2))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-RateLimit-Remaining", "1"));
            mockMvc.perform(get("/api/v1/gateway/data/orders").header("X-API-Key", rawKey2))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-RateLimit-Remaining", "0"));
            mockMvc.perform(get("/api/v1/gateway/data/orders").header("X-API-Key", rawKey2))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(header().exists("Retry-After"));

            // 6) Revoke old key -> immediately rejected 401
            mockMvc.perform(post("/api/v1/portal/keys/" + keyId + "/revoke")
                            .header("X-Admin-Key", ADMIN_KEY))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("REVOKED"));
            mockMvc.perform(get("/api/v1/gateway/data/orders").header("X-API-Key", rawKey1))
                    .andExpect(status().isUnauthorized());

            // 7) Usage metering recorded all 4 calls
            mockMvc.perform(get("/api/v1/portal/apps/" + appCode + "/usage")
                            .header("X-Admin-Key", ADMIN_KEY))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.usedCalls").value(4));

            // 8) Dispatch signed webhooks and verify HMAC-SHA256 signature
            int delivered = dispatcher.dispatchDueOnce();
            assertThat(delivered).isGreaterThanOrEqualTo(3);
            assertThat(receivedBody.get()).isNotBlank();
            assertThat(receivedSig.get()).startsWith("t=");
            long ts = Long.parseLong(receivedSig.get().split(",")[0].substring(2));
            assertThat(WebhookSigner.verify(signingSecret, ts, receivedBody.get(), receivedSig.get())).isTrue();
        } finally {
            receiver.stop(0);
        }
    }
}
