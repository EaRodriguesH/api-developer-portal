package com.portfolio.devportal.service;

import com.portfolio.devportal.config.AppConfig;
import com.portfolio.devportal.domain.WebhookDeliveryEntity;
import com.portfolio.devportal.domain.WebhookEndpointEntity;
import com.portfolio.devportal.repository.WebhookDeliveryRepository;
import com.portfolio.devportal.repository.WebhookEndpointRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class WebhookDispatcherService {

    private static final Logger log = LoggerFactory.getLogger(WebhookDispatcherService.class);

    private final WebhookDeliveryRepository deliveryRepository;
    private final WebhookEndpointRepository endpointRepository;
    private final RestClient restClient;
    private final AppConfig.WebhookProperties properties;
    private final TransactionTemplate txTemplate;
    private final Clock clock;

    public WebhookDispatcherService(WebhookDeliveryRepository deliveryRepository,
                                    WebhookEndpointRepository endpointRepository,
                                    RestClient webhookRestClient,
                                    AppConfig.WebhookProperties properties,
                                    TransactionTemplate txTemplate,
                                    Clock clock) {
        this.deliveryRepository = deliveryRepository;
        this.endpointRepository = endpointRepository;
        this.restClient = webhookRestClient;
        this.properties = properties;
        this.txTemplate = txTemplate;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.webhooks.poll-interval-ms:2000}")
    public void scheduledDispatch() {
        if (properties.dispatcherEnabled()) {
            dispatchDueOnce();
        }
    }

    private record DispatchTask(Long deliveryId, String deliveryKey, String eventType, String payloadJson,
                                String targetUrl, String signingSecret) {}

    public int dispatchDueOnce() {
        Instant now = clock.instant();
        Instant leaseUntil = now.plusSeconds(Math.max(30L, (properties.timeoutMs() / 1000L) + 15L));
        // Short transaction to claim due deliveries with IN_PROGRESS + lease
        List<DispatchTask> tasks = txTemplate.execute(status -> {
            List<WebhookDeliveryEntity> due = deliveryRepository.findDueForUpdate(now, PageRequest.of(0, 20));
            List<DispatchTask> out = new ArrayList<>();
            for (WebhookDeliveryEntity d : due) {
                WebhookEndpointEntity ep = endpointRepository.findById(d.getEndpointId()).orElse(null);
                if (ep != null && ep.isActive()) {
                    d.markInProgress(leaseUntil);
                    deliveryRepository.save(d);
                    out.add(new DispatchTask(d.getId(), d.getDeliveryId(), d.getEventType(), d.getPayloadJson(),
                            ep.getTargetUrl(), ep.getSigningSecret()));
                } else {
                    d.markFailed(null, "Webhook endpoint inactive or deleted", properties.maxAttempts(), now);
                    deliveryRepository.save(d);
                }
            }
            deliveryRepository.flush();
            return out;
        });

        if (tasks == null || tasks.isEmpty()) {
            return 0;
        }

        int delivered = 0;
        for (DispatchTask task : tasks) {
            Integer httpStatus = null;
            String error = null;
            boolean ok = false;
            try {
                // Re-validate target URL and all resolved IPs at dispatch time (mitigates DNS rebinding)
                WebhookUrlValidator.validate(task.targetUrl(), properties.allowLoopbackTargets());
                long ts = clock.instant().getEpochSecond();
                String signature = WebhookSigner.signHeader(task.signingSecret(), ts, task.payloadJson());
                ResponseEntity<Void> resp = restClient.post()
                        .uri(task.targetUrl())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Portal-Delivery", task.deliveryKey())
                        .header("X-Portal-Event", task.eventType())
                        .header("X-Portal-Signature", signature)
                        .body(task.payloadJson())
                        .retrieve()
                        .toBodilessEntity();
                httpStatus = resp.getStatusCode().value();
                ok = resp.getStatusCode().is2xxSuccessful();
                if (!ok) {
                    error = "Non-2xx HTTP status: " + httpStatus;
                }
            } catch (Exception ex) {
                log.warn("Webhook delivery {} failed: {}", task.deliveryKey(), ex.getMessage());
                error = ex.getMessage();
            }

            final boolean success = ok;
            final Integer statusCode = httpStatus;
            final String errMsg = error;
            txTemplate.executeWithoutResult(st -> deliveryRepository.findById(task.deliveryId()).ifPresent(d -> {
                if (success) {
                    d.markDelivered(statusCode != null ? statusCode : 200, clock.instant());
                } else {
                    d.markFailed(statusCode, errMsg, properties.maxAttempts(), clock.instant());
                }
                deliveryRepository.save(d);
            }));
            if (success) {
                delivered++;
            }
        }
        return delivered;
    }

    public int requeueDeadLetters() {
        Integer count = txTemplate.execute(st -> {
            List<WebhookDeliveryEntity> dead = deliveryRepository.findDeadLettersForUpdate();
            Instant now = clock.instant();
            for (WebhookDeliveryEntity d : dead) {
                d.requeue(now);
            }
            deliveryRepository.saveAll(dead);
            return dead.size();
        });
        return count != null ? count : 0;
    }
}
