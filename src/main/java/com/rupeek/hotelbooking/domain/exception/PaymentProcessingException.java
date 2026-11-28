package com.rupeek.hotelbooking.domain.exception;

/**
 * Raised when payment execution fails or encounters an unrecoverable gateway error.
 */
public class PaymentProcessingException extends DomainException {

    public PaymentProcessingException(String message) {
        super("PAYMENT_PROCESSING_ERROR", message);
    }

    public PaymentProcessingException(String message, Throwable cause) {
        super("PAYMENT_PROCESSING_ERROR", message, cause);
    }
}
