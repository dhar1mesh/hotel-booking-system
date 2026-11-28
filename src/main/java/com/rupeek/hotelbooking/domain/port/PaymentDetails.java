package com.rupeek.hotelbooking.domain.port;

import com.rupeek.hotelbooking.domain.model.PaymentMethodType;

/**
 * Common abstraction for payment method payloads. New payment methods can implement
 * this interface and register a matching {@link PaymentMethodHandler}.
 */
public interface PaymentDetails {

    PaymentMethodType methodType();
}
