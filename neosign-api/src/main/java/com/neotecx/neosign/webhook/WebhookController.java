package com.neotecx.neosign.webhook;

import java.util.List;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspaces/{tenant}/webhooks")
public class WebhookController {

    private final WebhookSubscriptionService service;

    public WebhookController(WebhookSubscriptionService service) {
        this.service = service;
    }

    @GetMapping
    public List<WebhookSubscriptionService.SubscriptionView> list(@PathVariable long tenant) {
        return service.list(tenant);
    }

    @PostMapping
    public ResponseEntity<WebhookSubscriptionService.SubscriptionWithSecret> create(@PathVariable long tenant,
            @RequestBody WebhookSubscriptionService.SubscriptionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
            .body(service.create(tenant, request));
    }

    @PutMapping("/{id}")
    public WebhookSubscriptionService.SubscriptionView update(@PathVariable long tenant, @PathVariable long id,
            @RequestBody WebhookSubscriptionService.SubscriptionRequest request) {
        return service.update(tenant, id, request);
    }

    @PostMapping("/{id}/activate")
    public WebhookSubscriptionService.SubscriptionView activate(@PathVariable long tenant, @PathVariable long id) {
        return service.setActive(tenant, id, true);
    }

    @PostMapping("/{id}/deactivate")
    public WebhookSubscriptionService.SubscriptionView deactivate(@PathVariable long tenant, @PathVariable long id) {
        return service.setActive(tenant, id, false);
    }

    @PostMapping("/{id}/rotate-secret")
    public ResponseEntity<WebhookSubscriptionService.SubscriptionWithSecret> rotate(@PathVariable long tenant,
            @PathVariable long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.rotateSecret(tenant, id));
    }

    @GetMapping("/{id}/deliveries")
    public List<WebhookSubscriptionService.DeliveryView> deliveries(@PathVariable long tenant, @PathVariable long id,
            @RequestParam(defaultValue = "50") int limit) {
        return service.deliveries(tenant, id, limit);
    }

    @PostMapping("/deliveries/{deliveryId}/retry")
    public ResponseEntity<Void> retry(@PathVariable long tenant, @PathVariable long deliveryId) {
        service.retryDelivery(tenant, deliveryId);
        return ResponseEntity.accepted().build();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalid(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("message", ex.getMessage()));
    }
}
