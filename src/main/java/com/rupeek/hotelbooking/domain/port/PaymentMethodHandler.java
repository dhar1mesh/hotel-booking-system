package com.rupeek.hotelbooking.domain.port;

import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.PaymentMethodType;

/**
 * Strategy interface for validating method-specific payment inputs and constructing
 * gateway charge payloads.
 */
public interface PaymentMethodHandler {

    PaymentMethodType supportedType();

    void validate(PaymentDetails details);

    PaymentGateway.GatewayChargeRequest toGatewayRequest(
            Booking booking,
            PaymentDetails details,
            String idempotencyKey
    );
}
