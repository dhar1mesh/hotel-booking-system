package com.rupeek.hotelbooking.domain.model;

import com.rupeek.hotelbooking.domain.exception.ResourceNotFoundException;
import com.rupeek.hotelbooking.domain.exception.ValidationException;

import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Aggregate root representing a hotel/stay property onboarded under an {@link OwnerAccount}.
 */
public class Property {

    private final String id;
    private final String ownerId;
    private final String name;
    private final Location location;
    private final int starRating;
    private final Set<Amenity> amenities;
    private final Map<String, RoomType> roomTypesById = new LinkedHashMap<>();
    private final boolean active;
    private final Instant createdAt;

    public Property(
            String id,
            String ownerId,
            String name,
            Location location,
            int starRating,
            Set<Amenity> amenities,
            List<RoomType> roomTypes,
            Instant createdAt
    ) {
        if (id == null || id.isBlank()) {
            throw new ValidationException("Property id must not be blank");
        }
        if (ownerId == null || ownerId.isBlank()) {
            throw new ValidationException("Owner id must not be blank");
        }
        if (name == null || name.isBlank()) {
            throw new ValidationException("Property name must not be blank");
        }
        if (starRating < 1 || starRating > 5) {
            throw new ValidationException("Star rating must be between 1 and 5");
        }
        if (roomTypes == null || roomTypes.isEmpty()) {
            throw new ValidationException("Property must have at least one room type");
        }
        this.id = id.trim();
        this.ownerId = ownerId.trim();
        this.name = name.trim();
        this.location = Objects.requireNonNull(location, "Location must not be null");
        this.starRating = starRating;
        this.amenities = (amenities == null || amenities.isEmpty())
                ? Collections.emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(amenities));
        for (RoomType roomType : roomTypes) {
            if (roomTypesById.containsKey(roomType.id())) {
                throw new ValidationException("Duplicate room type id: " + roomType.id());
            }
            String normalizedName = roomType.name().toLowerCase();
            boolean duplicateName = roomTypesById.values().stream()
                    .anyMatch(existing -> existing.name().toLowerCase().equals(normalizedName));
            if (duplicateName) {
                throw new ValidationException("Duplicate room type name: " + roomType.name());
            }
            roomTypesById.put(roomType.id(), roomType);
        }
        this.active = true;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    public RoomType getRoomType(String roomTypeId) {
        RoomType roomType = roomTypesById.get(roomTypeId);
        if (roomType == null) {
            throw new ResourceNotFoundException("RoomType", roomTypeId);
        }
        return roomType;
    }

    public boolean supportsAmenities(Set<Amenity> required, RoomType roomType) {
        if (required == null || required.isEmpty()) {
            return true;
        }
        EnumSet<Amenity> combined = amenities.isEmpty()
                ? EnumSet.noneOf(Amenity.class)
                : EnumSet.copyOf(amenities);
        if (roomType != null && !roomType.amenities().isEmpty()) {
            combined.addAll(roomType.amenities());
        }
        return combined.containsAll(required);
    }

    public String getId() {
        return id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getName() {
        return name;
    }

    public Location getLocation() {
        return location;
    }

    public int getStarRating() {
        return starRating;
    }

    public Set<Amenity> getAmenities() {
        return amenities;
    }

    public Collection<RoomType> getRoomTypes() {
        return Collections.unmodifiableCollection(roomTypesById.values());
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
