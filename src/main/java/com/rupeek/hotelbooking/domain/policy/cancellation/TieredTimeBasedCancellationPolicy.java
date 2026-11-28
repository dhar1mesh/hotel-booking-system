package com.rupeek.hotelbooking.domain.policy.cancellation;

import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.BookingStatus;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.port.CancellationPolicy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * Time-based tiered refund policy:
 * <ul>
 *     <li>Unpaid (PENDING_PAYMENT) bookings: zero refund (no charge captured).</li>
 *     <li>48+ hours before check-in (14:00): 100% refund.</li>
 *     <li>24-48 hours before check-in: 50% refund.</li>
 *     <li>Under 24 hours before check-in: 0% refund.</li>
 * </ul>
 */
public class TieredTimeBasedCancellationPolicy implements CancellationPolicy {

    private static final LocalTime STANDARD_CHECK_IN_TIME = LocalTime.of(14, 0);
    private final ZoneId zoneId;

    public TieredTimeBasedCancellationPolicy() {
        this(ZoneId.of("Asia/Kolkata"));
    }

    public TieredTimeBasedCancellationPolicy(ZoneId zoneId) {
        this.zoneId = zoneId;
    }

    @Override
    public String name() {
        return "TIERED_TIME_BASED";
    }

    @Override
    public Money calculateRefund(Booking booking, Instant cancellationTime) {
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            return Money.zero(booking.getTotalAmount().currency());
        }
        Instant checkInInstant = booking.getDateRange().checkIn()
                .atTime(STANDARD_CHECK_IN_TIME)
                .atZone(zoneId)
                .toInstant();
        long hoursBeforeCheckIn = Duration.between(cancellationTime, checkInInstant).toHours();

        if (hoursBeforeCheckIn >= 48) {
            return booking.getTotalAmount();
        }
        if (hoursBeforeCheckIn >= 24) {
            return booking.getTotalAmount().percentage(50);
        }
        return Money.zero(booking.getTotalAmount().currency());
    }
}
