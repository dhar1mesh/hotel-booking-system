package com.rupeek.hotelbooking.domain.model;

/**
 * Supported payment instruments. New methods can be plugged in by implementing
 * {@link com.rupeek.hotelbooking.domain.port.PaymentMethodHandler}.
 */
public enum PaymentMethodType {
    CARD,
    UPI,
    WALLET
}
