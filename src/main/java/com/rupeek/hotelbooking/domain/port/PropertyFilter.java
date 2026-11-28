package com.rupeek.hotelbooking.domain.port;

import java.util.Optional;

/**
 * Composable search filter seam. New filters can be added as independent implementations
 * without modifying the discovery service.
 */
public interface PropertyFilter {

    /**
     * Evaluates a property search candidate against the criteria and returns a filtered result
     * (potentially narrowing available room options) or empty if the property does not match.
     */
    Optional<PropertySearchResult> apply(PropertySearchResult candidate, PropertySearchCriteria criteria);
}
