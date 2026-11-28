package com.rupeek.hotelbooking.domain.port;

import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Money;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Search query and optional filter attributes for property discovery.
 */
public record PropertySearchCriteria(
        String city,
        String locality,
        DateRange dateRange,
        int guestCount,
        int roomCount,
        Money minPricePerNight,
        Money maxPricePerNight,
        Integer minStarRating,
        Set<Amenity> requiredAmenities
) {

    public PropertySearchCriteria {
        Objects.requireNonNull(dateRange, "dateRange must not be null");
        if (guestCount <= 0) {
            throw new ValidationException("guestCount must be at least 1");
        }
        if (roomCount <= 0) {
            throw new ValidationException("roomCount must be at least 1");
        }
        if (minStarRating != null && (minStarRating < 1 || minStarRating > 5)) {
            throw new ValidationException("minStarRating must be between 1 and 5");
        }
        if (minPricePerNight != null && maxPricePerNight != null
                && minPricePerNight.compareTo(maxPricePerNight) > 0) {
            throw new ValidationException("minPricePerNight cannot exceed maxPricePerNight");
        }
        city = (city == null || city.isBlank()) ? null : city.trim();
        locality = (locality == null || locality.isBlank()) ? null : locality.trim();
        requiredAmenities = (requiredAmenities == null || requiredAmenities.isEmpty())
                ? Collections.emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(requiredAmenities));
    }
}
