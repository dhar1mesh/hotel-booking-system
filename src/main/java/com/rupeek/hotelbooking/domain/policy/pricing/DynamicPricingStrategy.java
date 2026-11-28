package com.rupeek.hotelbooking.domain.policy.pricing;

import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.PriceBreakdown;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.model.RoomType;
import com.rupeek.hotelbooking.domain.port.PricingStrategy;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Dynamic pricing strategy applying weekend surge (Fri/Sat nights) and high-occupancy surge.
 */
public class DynamicPricingStrategy implements PricingStrategy {

    private static final BigDecimal WEEKEND_MULTIPLIER = new BigDecimal("1.20");
    private static final BigDecimal HIGH_OCCUPANCY_MULTIPLIER = new BigDecimal("1.15");
    private static final double HIGH_OCCUPANCY_THRESHOLD = 0.70;

    @Override
    public String name() {
        return "DYNAMIC_WEEKEND_AND_OCCUPANCY";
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
        Money baseTotal = basePerNight.multiply(dateRange.nights()).multiply(roomCount);

        boolean highOccupancy = occupancyRatio >= HIGH_OCCUPANCY_THRESHOLD;
        List<PriceBreakdown.NightlyRate> nightlyRates = new ArrayList<>();
        Money total = Money.zero(basePerNight.currency());

        for (LocalDate night : dateRange.eachNight()) {
            Money rate = basePerNight;
            if (isWeekendNight(night)) {
                rate = rate.multiply(WEEKEND_MULTIPLIER);
            }
            if (highOccupancy) {
                rate = rate.multiply(HIGH_OCCUPANCY_MULTIPLIER);
            }
            nightlyRates.add(new PriceBreakdown.NightlyRate(night, rate));
            total = total.add(rate.multiply(roomCount));
        }

        Money adjustment = total.subtract(baseTotal);
        return new PriceBreakdown(baseTotal, adjustment, total, name(), nightlyRates);
    }

    private boolean isWeekendNight(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        return day == DayOfWeek.FRIDAY || day == DayOfWeek.SATURDAY;
    }
}
