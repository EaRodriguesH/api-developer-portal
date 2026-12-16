package com.portfolio.devportal.web;

import com.portfolio.devportal.service.DeveloperPortalService;
import com.portfolio.devportal.service.WebhookDispatcherService;
import com.portfolio.devportal.web.dto.PortalDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/portal")
public class PortalController {

    private final DeveloperPortalService service;
    private final WebhookDispatcherService dispatcher;

    public PortalController(DeveloperPortalService service, WebhookDispatcherService dispatcher) {
        this.service = service;
        this.dispatcher = dispatcher;
    }

    @PostMapping("/apps")
    @ResponseStatus(HttpStatus.CREATED)
    public AppResponse createApp(@Valid @RequestBody CreateAppRequest req) {
        return service.createApp(req);
    }

    @GetMapping("/apps")
    public List<AppResponse> listApps() {
        return service.listApps();
    }

    @PostMapping("/apps/{appCode}/keys")
    @ResponseStatus(HttpStatus.CREATED)
    public IssuedKeyResponse issueKey(@PathVariable String appCode, @Valid @RequestBody IssueKeyRequest req) {
        return service.issueKey(appCode, req);
    }

    @GetMapping("/apps/{appCode}/keys")
    public List<ApiKeySummaryResponse> listKeys(@PathVariable String appCode) {
        return service.listKeys(appCode);
    }

    @PostMapping("/keys/{keyId}/rotate")
    public RotateKeyResponse rotateKey(@PathVariable String keyId, @Valid @RequestBody RotateKeyRequest req) {
        return service.rotateKey(keyId, req);
    }

    @PostMapping("/keys/{keyId}/revoke")
    public ApiKeySummaryResponse revokeKey(@PathVariable String keyId) {
        return service.revokeKey(keyId);
    }

    @GetMapping("/apps/{appCode}/usage")
    public UsageSummaryResponse getUsage(@PathVariable String appCode) {
        return service.getUsage(appCode);
    }

    @PostMapping("/apps/{appCode}/webhooks")
    @ResponseStatus(HttpStatus.CREATED)
    public WebhookEndpointResponse registerWebhook(@PathVariable String appCode,
                                                   @Valid @RequestBody CreateWebhookRequest req) {
        return service.registerWebhook(appCode, req);
    }

    @GetMapping("/apps/{appCode}/webhooks")
    public List<WebhookEndpointResponse> listWebhooks(@PathVariable String appCode) {
        return service.listWebhooks(appCode);
    }

    @GetMapping("/apps/{appCode}/webhooks/deliveries")
    public List<WebhookDeliveryResponse> listDeliveries(@PathVariable String appCode) {
        return service.listDeliveries(appCode);
    }

    @PostMapping("/webhooks/deliveries/dispatch")
    public Map<String, Integer> triggerDispatch() {
        return Map.of("deliveredCount", dispatcher.dispatchDueOnce());
    }

    @PostMapping("/webhooks/deliveries/requeue-dead-letters")
    public Map<String, Integer> requeueDeadLetters() {
        return Map.of("requeuedCount", dispatcher.requeueDeadLetters());
    }
}
