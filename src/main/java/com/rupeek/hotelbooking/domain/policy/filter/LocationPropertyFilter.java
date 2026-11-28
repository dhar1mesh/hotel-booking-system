package com.rupeek.hotelbooking.domain.policy.filter;

import com.rupeek.hotelbooking.domain.model.Location;
import com.rupeek.hotelbooking.domain.port.PropertyFilter;
import com.rupeek.hotelbooking.domain.port.PropertySearchCriteria;
import com.rupeek.hotelbooking.domain.port.PropertySearchResult;

import java.util.Optional;

public class LocationPropertyFilter implements PropertyFilter {

    @Override
    public Optional<PropertySearchResult> apply(PropertySearchResult candidate, PropertySearchCriteria criteria) {
        Location location = candidate.property().getLocation();
        if (location.matchesCity(criteria.city()) && location.matchesLocality(criteria.locality())) {
            return Optional.of(candidate);
        }
        return Optional.empty();
    }
}
