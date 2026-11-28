package com.rupeek.hotelbooking.domain.port;

import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.Money;

import java.time.Instant;

/**
 * Pluggable cancellation and refund policy seam.
 */
public interface CancellationPolicy {

    String name();

    Money calculateRefund(Booking booking, Instant cancellationTime);
}
