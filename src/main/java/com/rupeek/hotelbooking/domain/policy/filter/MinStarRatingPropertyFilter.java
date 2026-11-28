package com.rupeek.hotelbooking.domain.policy.filter;

import com.rupeek.hotelbooking.domain.port.PropertyFilter;
import com.rupeek.hotelbooking.domain.port.PropertySearchCriteria;
import com.rupeek.hotelbooking.domain.port.PropertySearchResult;

import java.util.Optional;

public class MinStarRatingPropertyFilter implements PropertyFilter {

    @Override
    public Optional<PropertySearchResult> apply(PropertySearchResult candidate, PropertySearchCriteria criteria) {
        Integer minStars = criteria.minStarRating();
        if (minStars == null || candidate.property().getStarRating() >= minStars) {
            return Optional.of(candidate);
        }
        return Optional.empty();
    }
}
