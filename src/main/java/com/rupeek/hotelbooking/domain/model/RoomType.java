package com.rupeek.hotelbooking.domain.model;

import com.rupeek.hotelbooking.domain.exception.ValidationException;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Defines a bookable category of rooms within a property (e.g., Deluxe, Suite) and its inventory count.
 */
public record RoomType(
        String id,
        String name,
        String description,
        int maxGuests,
        int totalRooms,
        Money basePricePerNight,
        Set<Amenity> amenities
) {

    public RoomType {
        if (id == null || id.isBlank()) {
            throw new ValidationException("RoomType id must not be blank");
        }
        if (name == null || name.isBlank()) {
            throw new ValidationException("RoomType name must not be blank");
        }
        if (maxGuests <= 0) {
            throw new ValidationException("RoomType maxGuests must be at least 1");
        }
        if (totalRooms <= 0) {
            throw new ValidationException("RoomType totalRooms must be at least 1");
        }
        if (basePricePerNight == null || !basePricePerNight.isPositive()) {
            throw new ValidationException("RoomType basePricePerNight must be positive");
        }
        id = id.trim();
        name = name.trim();
        description = description == null ? "" : description.trim();
        amenities = (amenities == null || amenities.isEmpty())
                ? Collections.emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(amenities));
    }

    public boolean canAccommodate(int guestCount, int roomCount) {
        if (guestCount <= 0 || roomCount <= 0) {
            return false;
        }
        return guestCount <= maxGuests * roomCount;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof RoomType other)) return false;
        return Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
