package com.moodbuds.refund;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.moodbuds.common.ApiException;
import com.moodbuds.customer.CustomerProfileService;
import com.moodbuds.payment.RazorpayGateway;
import com.moodbuds.refund.api.RefundDtos.RefundResponse;
import com.moodbuds.refund.api.RefundDtos.RefundSpeed;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class RefundServiceTest {
    @Test
    void recoversProviderRefundWhenCreateResponseWasLost() {
        RefundStore store = mock(RefundStore.class);
        RazorpayGateway gateway = mock(RazorpayGateway.class);
        var service = new RefundService(store, gateway, mock(CustomerProfileService.class));
        var operation = new RefundStore.Operation(3, "PENDING", 100, "INR", "refund-key-123",
                null, "pay_123", "MB-123", "Customer return", RefundSpeed.NORMAL);
        var raw = JsonNodeFactory.instance.objectNode()
                .put("receipt", "MB-RF-3")
                .set("notes", JsonNodeFactory.instance.objectNode().put("moodbuds_refund_receipt", "MB-RF-3"));
        var provider = new RazorpayGateway.ProviderRefund("rfnd_123", "pay_123", 100, "INR",
                "processed", "normal", "normal", "provider-reference", raw);
        RefundResponse expected = mock(RefundResponse.class);

        when(store.recordAttempt(3)).thenReturn(operation);
        when(gateway.createRefund("pay_123", 100, "MB-RF-3", "Customer return",
                "refund-key-123", "NORMAL")).thenThrow(new ApiException(HttpStatus.BAD_GATEWAY,
                "RAZORPAY_API_ERROR", "Razorpay could not process the payment request"));
        when(gateway.fetchRefundsForPayment("pay_123")).thenReturn(List.of(provider));
        when(store.apply(3, provider)).thenReturn(expected);

        assertThat(service.process(3)).isSameAs(expected);
        verify(store, never()).recordProviderFailure(anyLong(), any(ApiException.class));
    }
}
