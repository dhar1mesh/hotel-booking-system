package com.rupeek.hotelbooking.domain.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Detailed price breakdown computed by a {@link com.rupeek.hotelbooking.domain.port.PricingStrategy}.
 */
public record PriceBreakdown(
        Money baseAmount,
        Money dynamicAdjustment,
        Money totalAmount,
        String pricingStrategyName,
        List<NightlyRate> nightlyRates
) {

    public PriceBreakdown {
        Objects.requireNonNull(baseAmount, "baseAmount must not be null");
        Objects.requireNonNull(dynamicAdjustment, "dynamicAdjustment must not be null");
        Objects.requireNonNull(totalAmount, "totalAmount must not be null");
        pricingStrategyName = pricingStrategyName == null ? "BASE" : pricingStrategyName;
        nightlyRates = nightlyRates == null ? List.of() : List.copyOf(nightlyRates);
    }

    public record NightlyRate(LocalDate date, Money ratePerRoom) {
    }
}
