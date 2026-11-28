package com.rupeek.hotelbooking.domain.model;

import com.rupeek.hotelbooking.domain.exception.ValidationException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Half-open stay interval {@code [checkIn, checkOut)}.
 * Back-to-back stays where one guest checks out on day D and another checks in on day D do not overlap.
 */
public record DateRange(LocalDate checkIn, LocalDate checkOut) {

    public DateRange {
        if (checkIn == null || checkOut == null) {
            throw new ValidationException("Check-in and check-out dates are required");
        }
        if (!checkIn.isBefore(checkOut)) {
            throw new ValidationException(
                    "Check-out date (%s) must be strictly after check-in date (%s)".formatted(checkOut, checkIn)
            );
        }
    }

    public int nights() {
        return (int) ChronoUnit.DAYS.between(checkIn, checkOut);
    }

    public boolean overlaps(DateRange other) {
        if (other == null) {
            return false;
        }
        return this.checkIn.isBefore(other.checkOut) && other.checkIn.isBefore(this.checkOut);
    }

    public List<LocalDate> eachNight() {
        return checkIn.datesUntil(checkOut).toList();
    }
}
