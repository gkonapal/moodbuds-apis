package com.moodbuds.shipping;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class ShiprocketGatewayTest {
    private final ShippingProperties properties = new ShippingProperties("MOCK", "FREE", null, null, null,
            "Primary", "560001", "test-token", null, Duration.ofMinutes(15), 0L,
            500, new BigDecimal("25"), new BigDecimal("20"), new BigDecimal("5"),
            null, null, null, null, null, null, null);
    private final ShiprocketGateway gateway = new ShiprocketGateway(properties, RestClient.builder());

    @Test
    void mockQuoteReturnsDeterministicServiceabilityAndEta() {
        var quote = gateway.quote("560001", "110001", 750, new BigDecimal("25"),
                new BigDecimal("20"), new BigDecimal("5"), 219900, false);

        assertThat(quote.serviceable()).isTrue();
        assertThat(quote.courierName()).isEqualTo("MoodBuds Mock Express");
        assertThat(quote.estimatedDeliveryDate()).isNotNull();
        assertThat(quote.charge()).isPositive();
    }

    @Test
    void mockQuoteRejectsReservedFailurePincode() {
        assertThat(gateway.quote("560001", "999001", 500, new BigDecimal("25"),
                new BigDecimal("20"), new BigDecimal("5"), 10000, false).serviceable()).isFalse();
    }

    @Test
    void mockForwardOrderWaitsForPackingBeforeAwbAndPickup() {
        var quote = gateway.quote("560001", "110001", 500, new BigDecimal("25"),
                new BigDecimal("20"), new BigDecimal("5"), 10000, false);
        var customer = new ShippingGateway.Contact("Test", "Customer", "test@example.com", "9999999999",
                "Address", "", "Delhi", "Delhi", "India", "110001");
        var order = new ShippingGateway.ForwardOrder(1, "MB-TEST", java.time.LocalDate.now(), customer,
                java.util.List.of(new ShippingGateway.LineItem("Product", "SKU-1", 1, 10000)), 10000,
                new ShippingGateway.Parcel(500, new BigDecimal("25"), new BigDecimal("20"), new BigDecimal("5")));

        var created = gateway.createForward(order, quote);

        assertThat(created.status()).isEqualTo("ORDER_CREATED");
        assertThat(created.awbCode()).isNull();
        assertThat(created.pickupStatus()).isEqualTo("NOT_SCHEDULED");

        var dispatched = gateway.dispatchForward(created.providerOrderId(), created.providerShipmentId(), quote);

        assertThat(dispatched.providerOrderId()).isEqualTo(created.providerOrderId());
        assertThat(dispatched.providerShipmentId()).isEqualTo(created.providerShipmentId());
        assertThat(dispatched.awbCode()).startsWith("MOCKAWB");
        assertThat(dispatched.status()).isEqualTo("PICKUP_SCHEDULED");
        assertThat(dispatched.pickupStatus()).isEqualTo("SCHEDULED");
    }

    @Test
    void normalizesProviderStatuses() {
        assertThat(ShiprocketGateway.normalize("Out For Delivery")).isEqualTo("OUT_FOR_DELIVERY");
        assertThat(ShiprocketGateway.normalize("Delivered")).isEqualTo("DELIVERED");
        assertThat(ShiprocketGateway.normalize("Return Picked Up")).isEqualTo("RETURN_IN_TRANSIT");
        assertThat(ShiprocketGateway.normalize("Undelivered")).isEqualTo("UNDELIVERED");
        assertThat(ShiprocketGateway.normalize("RTO Delivered")).isEqualTo("RTO_DELIVERED");
        assertThat(ShiprocketGateway.normalize("RTO In-Transit")).isEqualTo("RTO_IN_TRANSIT");
        assertThat(ShiprocketGateway.normalize("Pickup Exception")).isEqualTo("EXCEPTION");
        assertThat(ShiprocketGateway.normalize("Lost")).isEqualTo("LOST");
        assertThat(ShiprocketGateway.normalize("ReadyForReceive")).isEqualTo("AWB_ASSIGNED");
    }
}
