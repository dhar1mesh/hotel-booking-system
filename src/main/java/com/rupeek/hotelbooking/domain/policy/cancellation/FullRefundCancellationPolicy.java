package com.rupeek.hotelbooking.domain.policy.cancellation;

import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.BookingStatus;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.port.CancellationPolicy;

import java.time.Instant;

/**
 * Alternative pluggable cancellation policy granting a full refund on all confirmed bookings.
 */
public class FullRefundCancellationPolicy implements CancellationPolicy {

    @Override
    public String name() {
        return "FLEXIBLE_FULL_REFUND";
    }

    @Override
    public Money calculateRefund(Booking booking, Instant cancellationTime) {
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            return Money.zero(booking.getTotalAmount().currency());
        }
        return booking.getTotalAmount();
    }
}
