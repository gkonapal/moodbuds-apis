package com.moodbuds.shipping.api;

import com.moodbuds.shipping.ShippingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shipping")
public class ShiprocketWebhookController {
    private final ShippingService shipping;

    public ShiprocketWebhookController(ShippingService shipping) { this.shipping = shipping; }

    @PostMapping({"/provider-events", "/shiprocket/webhook"})
    ResponseEntity<Void> webhook(@RequestHeader(name = "x-api-key", required = false) String apiKey,
                                 @RequestHeader(name = "X-Shiprocket-Token", required = false) String legacyToken,
                                 @RequestBody String body) {
        shipping.processWebhook(apiKey == null || apiKey.isBlank() ? legacyToken : apiKey, body);
        return ResponseEntity.ok().build();
    }
}
