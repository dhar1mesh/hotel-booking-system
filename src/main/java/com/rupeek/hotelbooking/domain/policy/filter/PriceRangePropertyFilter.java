package com.rupeek.hotelbooking.domain.policy.filter;

import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.port.AvailableRoomOption;
import com.rupeek.hotelbooking.domain.port.PropertyFilter;
import com.rupeek.hotelbooking.domain.port.PropertySearchCriteria;
import com.rupeek.hotelbooking.domain.port.PropertySearchResult;

import java.util.List;
import java.util.Optional;

/**
 * Filters available room options by effective nightly price range.
 */
public class PriceRangePropertyFilter implements PropertyFilter {

    @Override
    public Optional<PropertySearchResult> apply(PropertySearchResult candidate, PropertySearchCriteria criteria) {
        Money min = criteria.minPricePerNight();
        Money max = criteria.maxPricePerNight();
        if (min == null && max == null) {
            return Optional.of(candidate);
        }
        List<AvailableRoomOption> matchingRooms = candidate.availableRoomOptions().stream()
                .filter(option -> matchesPrice(option.effectivePricePerNight(), min, max))
                .toList();
        if (matchingRooms.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new PropertySearchResult(candidate.property(), matchingRooms));
    }

    private boolean matchesPrice(Money price, Money min, Money max) {
        if (min != null && price.compareTo(min) < 0) {
            return false;
        }
        if (max != null && price.compareTo(max) > 0) {
            return false;
        }
        return true;
    }
}
