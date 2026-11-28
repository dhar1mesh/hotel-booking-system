package com.rupeek.hotelbooking.domain.model;

import com.rupeek.hotelbooking.domain.exception.ValidationException;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable record of a payment attempt tied to a booking and an idempotency key.
 */
public record Payment(
        String id,
        String bookingId,
        String idempotencyKey,
        PaymentMethodType methodType,
        Money amount,
        PaymentStatus status,
        String gatewayTransactionId,
        String failureReason,
        Instant createdAt
) {

    public Payment {
        if (id == null || id.isBlank()) {
            throw new ValidationException("Payment id must not be blank");
        }
        if (bookingId == null || bookingId.isBlank()) {
            throw new ValidationException("Booking id must not be blank");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ValidationException("Idempotency key must not be blank");
        }
        Objects.requireNonNull(methodType, "methodType must not be null");
        Objects.requireNonNull(amount, "amount must not be null");
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
    }
}
