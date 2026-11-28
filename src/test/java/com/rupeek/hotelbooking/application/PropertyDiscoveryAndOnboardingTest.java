package com.rupeek.hotelbooking.application;

import com.rupeek.hotelbooking.domain.exception.DuplicateResourceException;
import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Location;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.OwnerAccount;
import com.rupeek.hotelbooking.domain.model.OwnerType;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.policy.filter.AmenitiesPropertyFilter;
import com.rupeek.hotelbooking.domain.policy.filter.LocationPropertyFilter;
import com.rupeek.hotelbooking.domain.policy.filter.MinStarRatingPropertyFilter;
import com.rupeek.hotelbooking.domain.policy.filter.PriceRangePropertyFilter;
import com.rupeek.hotelbooking.domain.policy.pricing.BasePricingStrategy;
import com.rupeek.hotelbooking.domain.port.PropertyFilter;
import com.rupeek.hotelbooking.domain.port.PropertySearchCriteria;
import com.rupeek.hotelbooking.domain.port.PropertySearchResult;
import com.rupeek.hotelbooking.infrastructure.concurrency.StripedInventoryLockManager;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryBookingRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryOwnerAccountRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryPropertyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PropertyDiscoveryAndOnboardingTest {

    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private Clock clock;
    private OwnerAndPropertyService ownerAndPropertyService;
    private PropertyDiscoveryService discoveryService;
    private BookingService bookingService;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
        var ownerRepo = new InMemoryOwnerAccountRepository();
        var propertyRepo = new InMemoryPropertyRepository();
        var bookingRepo = new InMemoryBookingRepository();
        var availabilityService = new InventoryAvailabilityService(bookingRepo);
        var lockManager = new StripedInventoryLockManager();
        var pricingStrategy = new BasePricingStrategy();

        ownerAndPropertyService = new OwnerAndPropertyService(ownerRepo, propertyRepo, clock);
        discoveryService = new PropertyDiscoveryService(
                propertyRepo,
                availabilityService,
                pricingStrategy,
                List.of(
                        new LocationPropertyFilter(),
                        new MinStarRatingPropertyFilter(),
                        new PriceRangePropertyFilter(),
                        new AmenitiesPropertyFilter()
                ),
                clock
        );
        bookingService = new BookingService(
                propertyRepo,
                bookingRepo,
                availabilityService,
                lockManager,
                pricingStrategy,
                clock
        );
    }

    @Test
    void standaloneAndMultiPropertyOwnersUseUnifiedModel() {
        OwnerAccount groupOwner = ownerAndPropertyService.registerOwner(
                new OwnerAndPropertyService.RegisterOwnerCommand("Apex Hospitality", "ops@apex.com", OwnerType.GROUP)
        );

        Property p1 = ownerAndPropertyService.onboardProperty(new OwnerAndPropertyService.OnboardPropertyCommand(
                groupOwner.getId(),
                "Apex Indiranagar",
                new Location("Bengaluru", "Indiranagar", "100 Feet Road", "India"),
                4,
                Set.of(Amenity.WIFI, Amenity.BREAKFAST),
                List.of(new OwnerAndPropertyService.RoomTypeSpec("Deluxe", "Queen bed", 2, 3, Money.inr(4000), Set.of(Amenity.AC)))
        ));

        Property p2 = ownerAndPropertyService.onboardProperty(new OwnerAndPropertyService.OnboardPropertyCommand(
                groupOwner.getId(),
                "Apex Koramangala",
                new Location("Bengaluru", "Koramangala", "80 Feet Road", "India"),
                5,
                Set.of(Amenity.WIFI, Amenity.POOL, Amenity.GYM),
                List.of(new OwnerAndPropertyService.RoomTypeSpec("Suite", "King suite", 4, 2, Money.inr(8500), Set.of(Amenity.AC)))
        ));

        Property standalone = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Ravi Villa",
                        "ravi@villa.com",
                        "Ravi Heritage Home",
                        new Location("Bengaluru", "Indiranagar", "12th Main", "India"),
                        3,
                        Set.of(Amenity.WIFI, Amenity.PARKING),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec("Standard", "Cozy room", 2, 1, Money.inr(2500), Set.of()))
                )
        );

        assertThat(ownerAndPropertyService.getPropertiesForOwner(groupOwner.getId()))
                .extracting(Property::getId)
                .containsExactlyInAnyOrder(p1.getId(), p2.getId());

        OwnerAccount standaloneOwner = ownerAndPropertyService.getOwner(standalone.getOwnerId());
        assertThat(standaloneOwner.getType()).isEqualTo(OwnerType.INDIVIDUAL);
        assertThat(standaloneOwner.getPropertyIds()).containsExactly(standalone.getId());

        assertThatThrownBy(() -> ownerAndPropertyService.registerOwner(
                new OwnerAndPropertyService.RegisterOwnerCommand("Dup", "ops@apex.com", OwnerType.GROUP)
        )).isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void searchFiltersByLocationPriceStarRatingAmenitiesAndPerNightAvailability() {
        Property budget = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host A", "hosta@test.com", "Urban Nest",
                        new Location("Bengaluru", "Indiranagar", "1st Cross", "India"),
                        3, Set.of(Amenity.WIFI),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec("Standard", "", 2, 2, Money.inr(2500), Set.of(Amenity.AC)))
                )
        );

        Property luxury = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host B", "hostb@test.com", "Grand Orchid",
                        new Location("Bengaluru", "Indiranagar", "2nd Cross", "India"),
                        5, Set.of(Amenity.WIFI, Amenity.POOL, Amenity.SPA),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec("Club Room", "", 2, 2, Money.inr(6000), Set.of(Amenity.AC)))
                )
        );

        LocalDate dec10 = LocalDate.of(2026, 12, 10);
        LocalDate dec12 = LocalDate.of(2026, 12, 12);
        LocalDate dec14 = LocalDate.of(2026, 12, 14);

        // Book 1 room Dec 10-12 and 1 room Dec 12-14 on Urban Nest (totalRooms = 2)
        // Searching Dec 10-14 must still show 1 room available per night!
        String urbanRoomId = budget.getRoomTypes().iterator().next().id();
        bookingService.createBooking(new BookingService.CreateBookingCommand(
                budget.getId(), urbanRoomId, "Guest 1", "g1@test.com", new DateRange(dec10, dec12), 2, 1
        ));
        bookingService.createBooking(new BookingService.CreateBookingCommand(
                budget.getId(), urbanRoomId, "Guest 2", "g2@test.com", new DateRange(dec12, dec14), 2, 1
        ));

        List<PropertySearchResult> results = discoveryService.search(new PropertySearchCriteria(
                "bengaluru", "indiranagar", new DateRange(dec10, dec14), 2, 1,
                Money.inr(2000), Money.inr(4000), 3, Set.of(Amenity.WIFI, Amenity.AC)
        ));

        assertThat(results).hasSize(1);
        assertThat(results.getFirst().property().getId()).isEqualTo(budget.getId());
        assertThat(results.getFirst().availableRoomOptions().getFirst().availableRooms()).isEqualTo(1);

        // Now book 1 more room on Dec 11-13 -> Urban Nest now has 2 booked on Dec 11-12 -> 0 available
        bookingService.createBooking(new BookingService.CreateBookingCommand(
                budget.getId(), urbanRoomId, "Guest 3", "g3@test.com",
                new DateRange(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 13)), 2, 1
        ));

        List<PropertySearchResult> afterExhausted = discoveryService.search(new PropertySearchCriteria(
                "Bengaluru", "Indiranagar", new DateRange(dec10, dec14), 2, 1,
                null, null, null, null
        ));

        assertThat(afterExhausted)
                .extracting(r -> r.property().getId())
                .containsExactly(luxury.getId());
    }

    @Test
    void customFilterCanBePluggedWithoutModifyingSearchService() {
        ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host A", "a@test.com", "Excluded Hotel",
                        new Location("Mumbai", "Bandra", "Hill Rd", "India"),
                        4, Set.of(Amenity.WIFI),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec("Deluxe", "", 2, 1, Money.inr(3000), Set.of()))
                )
        );
        Property kept = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host B", "b@test.com", "Boutique Stay",
                        new Location("Mumbai", "Bandra", "Pali Hill", "India"),
                        4, Set.of(Amenity.WIFI),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec("Deluxe", "", 2, 1, Money.inr(3000), Set.of()))
                )
        );

        PropertyFilter nameStartsWithBoutique = (candidate, criteria) ->
                candidate.property().getName().startsWith("Boutique")
                        ? Optional.of(candidate)
                        : Optional.empty();

        var customDiscovery = new PropertyDiscoveryService(
                new InMemoryPropertyRepository() {{
                    ownerAndPropertyService.getPropertiesForOwner(kept.getOwnerId()).forEach(this::save);
                }},
                new InventoryAvailabilityService(new InMemoryBookingRepository()),
                new BasePricingStrategy(),
                List.of(new LocationPropertyFilter(), nameStartsWithBoutique),
                clock
        );

        List<PropertySearchResult> results = customDiscovery.search(new PropertySearchCriteria(
                "Mumbai", null,
                new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 11)),
                1, 1, null, null, null, null
        ));
        assertThat(results).hasSize(1);
        assertThat(results.getFirst().property().getName()).isEqualTo("Boutique Stay");
    }

    @Test
    void pastCheckInDateIsRejectedInSearch() {
        assertThatThrownBy(() -> discoveryService.search(new PropertySearchCriteria(
                "Bengaluru", null,
                new DateRange(LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 22)),
                1, 1, null, null, null, null
        ))).isInstanceOf(ValidationException.class);
    }
}
