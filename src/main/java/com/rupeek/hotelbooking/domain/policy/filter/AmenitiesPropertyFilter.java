package com.rupeek.hotelbooking.domain.policy.filter;

import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.port.AvailableRoomOption;
import com.rupeek.hotelbooking.domain.port.PropertyFilter;
import com.rupeek.hotelbooking.domain.port.PropertySearchCriteria;
import com.rupeek.hotelbooking.domain.port.PropertySearchResult;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Retains room options whose property + room-type amenities satisfy all requested amenities.
 */
public class AmenitiesPropertyFilter implements PropertyFilter {

    @Override
    public Optional<PropertySearchResult> apply(PropertySearchResult candidate, PropertySearchCriteria criteria) {
        Set<Amenity> required = criteria.requiredAmenities();
        if (required == null || required.isEmpty()) {
            return Optional.of(candidate);
        }
        List<AvailableRoomOption> matchingRooms = candidate.availableRoomOptions().stream()
                .filter(option -> candidate.property().supportsAmenities(required, option.roomType()))
                .toList();
        if (matchingRooms.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new PropertySearchResult(candidate.property(), matchingRooms));
    }
}
