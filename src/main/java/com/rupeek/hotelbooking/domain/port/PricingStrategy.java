package com.rupeek.hotelbooking.domain.port;

import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.PriceBreakdown;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.model.RoomType;

/**
 * Pluggable pricing strategy seam supporting base, weekend, or occupancy-driven dynamic pricing.
 */
public interface PricingStrategy {

    String name();

    PriceBreakdown calculatePrice(
            Property property,
            RoomType roomType,
            DateRange dateRange,
            int roomCount,
            double occupancyRatio
    );
}
