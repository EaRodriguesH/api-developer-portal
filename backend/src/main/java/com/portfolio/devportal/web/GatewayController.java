package com.portfolio.devportal.web;

import com.portfolio.devportal.service.DeveloperPortalService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/gateway")
public class GatewayController {

    private final DeveloperPortalService service;

    public GatewayController(DeveloperPortalService service) {
        this.service = service;
    }

    @GetMapping("/data/{resource}")
    public ResponseEntity<Object> fetchMeteredResource(
            @PathVariable String resource,
            @RequestHeader(value = "X-API-Key", required = false) String apiKey) {
        if (resource == null || resource.isBlank() || resource.length() > 120) {
            throw new com.portfolio.devportal.service.ApiException(
                    HttpStatus.BAD_REQUEST, "Invalid Resource", "Resource name must be between 1 and 120 characters");
        }
        DeveloperPortalService.GatewayOutcome outcome = service.executeMeteredGatewayCall(apiKey, "/api/v1/gateway/data/" + resource);
        var p = outcome.permit();
        var headers = ResponseEntity.status(outcome.httpStatus())
                .header("X-RateLimit-Limit", String.valueOf(p.rateLimitPerMin()))
                .header("X-RateLimit-Remaining", String.valueOf(p.rateRemaining()))
                .header("X-Quota-Limit", String.valueOf(p.monthlyQuota()))
                .header("X-Quota-Remaining", String.valueOf(p.monthlyRemaining()));

        if (outcome.httpStatus() == 429) {
            ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, outcome.message());
            pd.setTitle("Limit Exceeded");
            return headers.header("Retry-After", String.valueOf(p.retryAfterSeconds())).body(pd);
        }

        return headers.body(Map.of(
                "resource", resource,
                "appCode", outcome.appCode(),
                "keyId", outcome.keyId(),
                "status", "OK"
        ));
    }
}
