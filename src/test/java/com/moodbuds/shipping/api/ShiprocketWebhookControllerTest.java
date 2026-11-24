package com.moodbuds.shipping.api;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.moodbuds.shipping.ShippingService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ShiprocketWebhookControllerTest {
    @Test
    void passesShiprocketApiKeyAndRawPayloadToShippingService() {
        ShippingService shipping = mock(ShippingService.class);
        var controller = new ShiprocketWebhookController(shipping);

        var response = controller.webhook("webhook-secret", null,
                "{\"awb\":\"AWB123\",\"current_status\":\"IN TRANSIT\"}");

        verify(shipping).processWebhook("webhook-secret",
                "{\"awb\":\"AWB123\",\"current_status\":\"IN TRANSIT\"}");
        org.assertj.core.api.Assertions.assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void keepsLegacyHeaderAsBackwardCompatibleFallback() {
        ShippingService shipping = mock(ShippingService.class);
        var controller = new ShiprocketWebhookController(shipping);

        controller.webhook(null, "legacy-secret", "{}");

        verify(shipping).processWebhook("legacy-secret", "{}");
    }
}
