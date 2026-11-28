package com.rupeek.hotelbooking.domain.policy.pricing;

import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.PriceBreakdown;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.model.RoomType;
import com.rupeek.hotelbooking.domain.port.PricingStrategy;

import java.util.List;

/**
 * Simple flat-rate pricing strategy using each room type's base nightly rate.
 */
public class BasePricingStrategy implements PricingStrategy {

    @Override
    public String name() {
        return "BASE_PRICING";
    }

    @Override
    public PriceBreakdown calculatePrice(
            Property property,
            RoomType roomType,
            DateRange dateRange,
            int roomCount,
            double occupancyRatio
    ) {
        Money basePerNight = roomType.basePricePerNight();
        List<PriceBreakdown.NightlyRate> nightlyRates = dateRange.eachNight().stream()
                .map(date -> new PriceBreakdown.NightlyRate(date, basePerNight))
                .toList();
        Money total = basePerNight.multiply(dateRange.nights()).multiply(roomCount);
        return new PriceBreakdown(
                total,
                Money.zero(basePerNight.currency()),
                total,
                name(),
                nightlyRates
        );
    }
}
