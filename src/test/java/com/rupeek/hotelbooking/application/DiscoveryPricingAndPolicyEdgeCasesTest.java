package com.rupeek.hotelbooking.application;

import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Location;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.PriceBreakdown;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.model.RoomType;
import com.rupeek.hotelbooking.domain.policy.cancellation.TieredTimeBasedCancellationPolicy;
import com.rupeek.hotelbooking.domain.policy.filter.AmenitiesPropertyFilter;
import com.rupeek.hotelbooking.domain.policy.filter.LocationPropertyFilter;
import com.rupeek.hotelbooking.domain.policy.filter.MinStarRatingPropertyFilter;
import com.rupeek.hotelbooking.domain.policy.filter.PriceRangePropertyFilter;
import com.rupeek.hotelbooking.domain.policy.pricing.BasePricingStrategy;
import com.rupeek.hotelbooking.domain.policy.pricing.DynamicPricingStrategy;
import com.rupeek.hotelbooking.domain.port.PropertySearchCriteria;
import com.rupeek.hotelbooking.domain.port.PropertySearchResult;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryBookingRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryOwnerAccountRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryPropertyRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DiscoveryPricingAndPolicyEdgeCasesTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Test
    void searchSortsByLowestEffectivePriceThenStarRatingDescThenNameAsc() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        var ownerRepo = new InMemoryOwnerAccountRepository();
        var propertyRepo = new InMemoryPropertyRepository();
        var bookingRepo = new InMemoryBookingRepository();
        var ownerAndPropertyService = new OwnerAndPropertyService(ownerRepo, propertyRepo, clock);
        var discoveryService = new PropertyDiscoveryService(
                propertyRepo,
                new InventoryAvailabilityService(bookingRepo),
                new BasePricingStrategy(),
                List.of(new LocationPropertyFilter(), new MinStarRatingPropertyFilter(),
                        new PriceRangePropertyFilter(), new AmenitiesPropertyFilter()),
                clock
        );

        ownerAndPropertyService.onboardStandaloneProperty(new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                "H1", "h1@test.com", "Zebra Inn",
                new Location("Bengaluru", "HSR", "Rd 1", "India"), 4, Set.of(),
                List.of(new OwnerAndPropertyService.RoomTypeSpec("Std", "", 2, 2, Money.inr(3000), Set.of()))
        ));
        ownerAndPropertyService.onboardStandaloneProperty(new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                "H2", "h2@test.com", "Alpha Grand",
                new Location("Bengaluru", "HSR", "Rd 2", "India"), 4, Set.of(),
                List.of(new OwnerAndPropertyService.RoomTypeSpec("Std", "", 2, 2, Money.inr(3000), Set.of()))
        ));
        ownerAndPropertyService.onboardStandaloneProperty(new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                "H3", "h3@test.com", "Royal Palace",
                new Location("Bengaluru", "HSR", "Rd 3", "India"), 5, Set.of(),
                List.of(new OwnerAndPropertyService.RoomTypeSpec("Std", "", 2, 2, Money.inr(3000), Set.of()))
        ));
        ownerAndPropertyService.onboardStandaloneProperty(new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                "H4", "h4@test.com", "Budget Pod",
                new Location("Bengaluru", "HSR", "Rd 4", "India"), 2, Set.of(),
                List.of(new OwnerAndPropertyService.RoomTypeSpec("Std", "", 2, 2, Money.inr(1500), Set.of()))
        ));

        List<PropertySearchResult> results = discoveryService.search(new PropertySearchCriteria(
                "Bengaluru", null,
                new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 11)),
                2, 1, null, null, null, null
        ));

        assertThat(results)
                .extracting(r -> r.property().getName())
                .containsExactly("Budget Pod", "Royal Palace", "Alpha Grand", "Zebra Inn");
    }

    @Test
    void searchNarrowsRoomOptionsWithinPropertyByPriceAndCapacity() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        var ownerRepo = new InMemoryOwnerAccountRepository();
        var propertyRepo = new InMemoryPropertyRepository();
        var bookingRepo = new InMemoryBookingRepository();
        var ownerAndPropertyService = new OwnerAndPropertyService(ownerRepo, propertyRepo, clock);
        var discoveryService = new PropertyDiscoveryService(
                propertyRepo,
                new InventoryAvailabilityService(bookingRepo),
                new BasePricingStrategy(),
                List.of(new PriceRangePropertyFilter()),
                clock
        );

        ownerAndPropertyService.onboardStandaloneProperty(new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                "Host", "mix@test.com", "Mixed Hotel",
                new Location("Mumbai", "Colaba", "Causeway", "India"), 4, Set.of(Amenity.WIFI),
                List.of(
                        new OwnerAndPropertyService.RoomTypeSpec("Compact", "", 2, 3, Money.inr(2500), Set.of()),
                        new OwnerAndPropertyService.RoomTypeSpec("Presidential", "", 4, 1, Money.inr(15000), Set.of())
                )
        ));

        DateRange dates = new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 11));

        List<PropertySearchResult> budgetMatches = discoveryService.search(new PropertySearchCriteria(
                null, null, dates, 2, 1, Money.inr(1000), Money.inr(5000), null, null
        ));
        assertThat(budgetMatches).hasSize(1);
        assertThat(budgetMatches.getFirst().availableRoomOptions())
                .extracting(opt -> opt.roomType().name())
                .containsExactly("Compact");

        List<PropertySearchResult> largeGroupMatches = discoveryService.search(new PropertySearchCriteria(
                null, null, dates, 4, 1, null, null, null, null
        ));
        assertThat(largeGroupMatches).hasSize(1);
        assertThat(largeGroupMatches.getFirst().availableRoomOptions())
                .extracting(opt -> opt.roomType().name())
                .containsExactly("Presidential");
    }

    @Test
    void dynamicPricingDistinguishesWeekdayWeekendAndOccupancyThresholdBoundaries() {
        DynamicPricingStrategy strategy = new DynamicPricingStrategy();
        RoomType room = new RoomType("rt-1", "Deluxe", "", 2, 10, Money.inr(1000), Set.of());
        Property prop = new Property(
                "p-1", "o-1", "Test", new Location("Delhi", "CP", "Block A", "India"),
                4, Set.of(), List.of(room), NOW
        );

        // 2026-12-10 is Thursday (weekday), 2026-12-11 is Friday (weekend), 2026-12-12 is Saturday (weekend)
        DateRange thuToSun = new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 13));

        // Occupancy 0.69 (< 0.70): Thu=1000, Fri=1200, Sat=1200 => 3400
        PriceBreakdown belowThreshold = strategy.calculatePrice(prop, room, thuToSun, 1, 0.69);
        assertThat(belowThreshold.baseAmount()).isEqualTo(Money.inr(3000));
        assertThat(belowThreshold.totalAmount()).isEqualTo(Money.inr(3400));

        // Occupancy 0.70 (>= 0.70): Thu=1150, Fri=1380, Sat=1380 => 3910
        PriceBreakdown atThreshold = strategy.calculatePrice(prop, room, thuToSun, 1, 0.70);
        assertThat(atThreshold.totalAmount()).isEqualTo(Money.inr(3910));

        // Pure weekday Mon-Wed with low occupancy -> zero dynamic adjustment
        DateRange monToWed = new DateRange(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 9));
        PriceBreakdown weekdayLow = strategy.calculatePrice(prop, room, monToWed, 1, 0.20);
        assertThat(weekdayLow.dynamicAdjustment()).isEqualTo(Money.inr(0));
        assertThat(weekdayLow.totalAmount()).isEqualTo(Money.inr(2000));
    }

    @Test
    void tieredCancellationPolicyExactHourBoundariesInIst() {
        TieredTimeBasedCancellationPolicy policy = new TieredTimeBasedCancellationPolicy(ZoneId.of("Asia/Kolkata"));
        // Check-in 2026-12-10 14:00+05:30 == 2026-12-10T08:30:00Z
        Booking confirmed = new Booking(
                "bkg-1", "p-1", "rt-1", "Guest", "g@test.com",
                new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12)),
                2, 1,
                new PriceBreakdown(Money.inr(10000), Money.inr(0), Money.inr(10000), "BASE", List.of()),
                NOW
        );
        confirmed.confirmPayment("pay-1", NOW.plusSeconds(10));

        Instant checkInCutoff = Instant.parse("2026-12-10T08:30:00Z");
        assertThat(policy.calculateRefund(confirmed, checkInCutoff.minusSeconds(48 * 3600)))
                .isEqualTo(Money.inr(10000));
        assertThat(policy.calculateRefund(confirmed, checkInCutoff.minusSeconds(48 * 3600 - 60)))
                .isEqualTo(Money.inr(5000));
        assertThat(policy.calculateRefund(confirmed, checkInCutoff.minusSeconds(24 * 3600)))
                .isEqualTo(Money.inr(5000));
        assertThat(policy.calculateRefund(confirmed, checkInCutoff.minusSeconds(24 * 3600 - 60)))
                .isEqualTo(Money.inr(0));
    }
}
