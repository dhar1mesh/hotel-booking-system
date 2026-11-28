package com.rupeek.hotelbooking.domain.port;

import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.PaymentMethodType;

import java.util.Map;

/**
 * Third-party payment gateway abstraction. Concrete production adapters or mocks implement this port.
 */
public interface PaymentGateway {

    GatewayChargeResponse charge(GatewayChargeRequest request);

    GatewayRefundResponse refund(GatewayRefundRequest request);

    record GatewayChargeRequest(
            String bookingId,
            String idempotencyKey,
            PaymentMethodType methodType,
            Money amount,
            Map<String, String> attributes
    ) {
    }

    record GatewayChargeResponse(
            boolean success,
            String transactionId,
            String failureReason
    ) {
    }

    record GatewayRefundRequest(
            String paymentId,
            String gatewayTransactionId,
            Money refundAmount,
            String reason
    ) {
    }

    record GatewayRefundResponse(
            boolean success,
            String refundTransactionId,
            String failureReason
    ) {
    }
}
