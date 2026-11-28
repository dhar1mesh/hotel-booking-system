package com.rupeek.hotelbooking.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable audit record captured when a booking is cancelled.
 */
public record CancellationDetails(
        String reason,
        Instant cancelledAt,
        Money refundAmount,
        String policyApplied
) {

    public CancellationDetails {
        reason = (reason == null || reason.isBlank()) ? "Guest requested cancellation" : reason.trim();
        Objects.requireNonNull(cancelledAt, "cancelledAt must not be null");
        Objects.requireNonNull(refundAmount, "refundAmount must not be null");
        Objects.requireNonNull(policyApplied, "policyApplied must not be null");
    }
}
