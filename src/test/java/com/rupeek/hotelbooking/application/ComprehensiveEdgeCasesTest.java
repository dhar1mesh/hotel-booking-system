package com.rupeek.hotelbooking.application;

import com.rupeek.hotelbooking.domain.exception.DuplicateResourceException;
import com.rupeek.hotelbooking.domain.exception.InsufficientInventoryException;
import com.rupeek.hotelbooking.domain.exception.ResourceNotFoundException;
import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.BookingStatus;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Location;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.OwnerType;
import com.rupeek.hotelbooking.domain.model.PaymentStatus;
import com.rupeek.hotelbooking.domain.model.PriceBreakdown;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.model.RoomType;
import com.rupeek.hotelbooking.domain.policy.cancellation.TieredTimeBasedCancellationPolicy;
import com.rupeek.hotelbooking.domain.policy.filter.AmenitiesPropertyFilter;
import com.rupeek.hotelbooking.domain.policy.filter.LocationPropertyFilter;
import com.rupeek.hotelbooking.domain.policy.filter.MinStarRatingPropertyFilter;
import com.rupeek.hotelbooking.domain.policy.filter.PriceRangePropertyFilter;
import com.rupeek.hotelbooking.domain.policy.payment.CardPaymentDetails;
import com.rupeek.hotelbooking.domain.policy.payment.CardPaymentHandler;
import com.rupeek.hotelbooking.domain.policy.payment.UpiPaymentDetails;
import com.rupeek.hotelbooking.domain.policy.payment.UpiPaymentHandler;
import com.rupeek.hotelbooking.domain.policy.pricing.BasePricingStrategy;
import com.rupeek.hotelbooking.domain.policy.pricing.DynamicPricingStrategy;
import com.rupeek.hotelbooking.domain.port.PropertySearchCriteria;
import com.rupeek.hotelbooking.domain.port.PropertySearchResult;
import com.rupeek.hotelbooking.infrastructure.concurrency.StripedInventoryLockManager;
import com.rupeek.hotelbooking.infrastructure.gateway.MockPaymentGateway;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryBookingRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryOwnerAccountRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryPaymentRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryPropertyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ComprehensiveEdgeCasesTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private Clock clock;
    private InMemoryOwnerAccountRepository ownerRepo;
    private InMemoryPropertyRepository propertyRepo;
    private InMemoryBookingRepository bookingRepo;
    private InMemoryPaymentRepository paymentRepo;
    private InventoryAvailabilityService availabilityService;
    private StripedInventoryLockManager lockManager;
    private OwnerAndPropertyService ownerAndPropertyService;
    private BookingService bookingService;
    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
        ownerRepo = new InMemoryOwnerAccountRepository();
        propertyRepo = new InMemoryPropertyRepository();
        bookingRepo = new InMemoryBookingRepository();
        paymentRepo = new InMemoryPaymentRepository();
        availabilityService = new InventoryAvailabilityService(bookingRepo);
        lockManager = new StripedInventoryLockManager();
        ownerAndPropertyService = new OwnerAndPropertyService(ownerRepo, propertyRepo, clock);
        bookingService = new BookingService(
                propertyRepo, bookingRepo, availabilityService, lockManager, new BasePricingStrategy(), clock
        );
        paymentService = new PaymentService(
                bookingRepo, paymentRepo, new MockPaymentGateway(), lockManager,
                List.of(new CardPaymentHandler(), new UpiPaymentHandler()), clock
        );
    }

    @Test
    void bookingRejectsPastDatesUnknownIdsAndZeroCounts() {
        Property prop = onboardMultiRoomProperty("edge1@test.com", 3);
        String roomId = prop.getRoomTypes().iterator().next().id();

        DateRange pastRange = new DateRange(LocalDate.of(2026, 11, 25), LocalDate.of(2026, 11, 27));
        DateRange futureRange = new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12));

        assertThatThrownBy(() -> bookingService.createBooking(new BookingService.CreateBookingCommand(
                prop.getId(), roomId, "Guest", "g@test.com", pastRange, 1, 1
        ))).isInstanceOf(ValidationException.class);

        assertThatThrownBy(() -> bookingService.createBooking(new BookingService.CreateBookingCommand(
                "missing-prop", roomId, "Guest", "g@test.com", futureRange, 1, 1
        ))).isInstanceOf(ResourceNotFoundException.class);

        assertThatThrownBy(() -> bookingService.createBooking(new BookingService.CreateBookingCommand(
                prop.getId(), "missing-room", "Guest", "g@test.com", futureRange, 1, 1
        ))).isInstanceOf(ResourceNotFoundException.class);

        assertThatThrownBy(() -> bookingService.createBooking(new BookingService.CreateBookingCommand(
                prop.getId(), roomId, "Guest", "g@test.com", futureRange, 1, 0
        ))).isInstanceOf(ValidationException.class);

        assertThatThrownBy(() -> bookingService.createBooking(new BookingService.CreateBookingCommand(
                prop.getId(), roomId, "Guest", "g@test.com", futureRange, 0, 1
        ))).isInstanceOf(ValidationException.class);
    }

    @Test
    void staggeredMultiRoomBookingsComputePerNightMinimumAvailabilityAccurately() {
        Property prop = onboardMultiRoomProperty("stagger@test.com", 4);
        String roomId = prop.getRoomTypes().iterator().next().id();

        LocalDate dec10 = LocalDate.of(2026, 12, 10);
        LocalDate dec12 = LocalDate.of(2026, 12, 12);
        LocalDate dec13 = LocalDate.of(2026, 12, 13);
        LocalDate dec15 = LocalDate.of(2026, 12, 15);

        // Book 2 rooms for [Dec 10, Dec 13)
        bookingService.createBooking(new BookingService.CreateBookingCommand(
                prop.getId(), roomId, "G1", "g1@test.com", new DateRange(dec10, dec13), 4, 2
        ));
        // Book 1 room for [Dec 12, Dec 15) -> Dec 12 has 3 rooms booked, Dec 10-11 have 2 booked
        bookingService.createBooking(new BookingService.CreateBookingCommand(
                prop.getId(), roomId, "G2", "g2@test.com", new DateRange(dec12, dec15), 2, 1
        ));

        // Searching/booking 2 rooms across [Dec 10, Dec 15) must fail (only 1 free on Dec 12)
        assertThatThrownBy(() -> bookingService.createBooking(new BookingService.CreateBookingCommand(
                prop.getId(), roomId, "G3", "g3@test.com", new DateRange(dec10, dec15), 2, 2
        ))).isInstanceOf(InsufficientInventoryException.class);

        // Booking 2 rooms for [Dec 10, Dec 12) must succeed (Dec 12 check-out is exclusive!)
        Booking validNonOverlapPeak = bookingService.createBooking(new BookingService.CreateBookingCommand(
                prop.getId(), roomId, "G4", "g4@test.com", new DateRange(dec10, dec12), 4, 2
        ));
        assertThat(validNonOverlapPeak.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
    }

    @Test
    void dynamicPricingSurgeExcludesPropertyWhenEffectiveRateExceedsMaxPriceFilter() {
        Property prop = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host", "surge@test.com", "Weekend Surge Hotel",
                        new Location("Bengaluru", "Whitefield", "ITPL Rd", "India"),
                        4, Set.of(Amenity.WIFI),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec(
                                "Deluxe", "", 2, 2, Money.inr(4000), Set.of()
                        ))
                )
        );
        var discovery = new PropertyDiscoveryService(
                propertyRepo,
                availabilityService,
                new DynamicPricingStrategy(),
                List.of(new LocationPropertyFilter(), new MinStarRatingPropertyFilter(),
                        new PriceRangePropertyFilter(), new AmenitiesPropertyFilter()),
                clock
        );

        // Mon-Wed (Dec 7-9): effective rate = 4000 <= 4500 -> included
        List<PropertySearchResult> weekdayResults = discovery.search(new PropertySearchCriteria(
                "Bengaluru", null,
                new DateRange(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 9)),
                2, 1, null, Money.inr(4500), null, null
        ));
        assertThat(weekdayResults).extracting(r -> r.property().getId()).containsExactly(prop.getId());

        // Fri-Sun (Dec 11-13): effective rate = 4800 > 4500 -> excluded
        List<PropertySearchResult> weekendResults = discovery.search(new PropertySearchCriteria(
                "Bengaluru", null,
                new DateRange(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 13)),
                2, 1, null, Money.inr(4500), null, null
        ));
        assertThat(weekendResults).isEmpty();
    }

    @Test
    void searchExcludesWhenCityMatchesButLocalityDoesNotOrRoomCountExceedsTotal() {
        onboardMultiRoomProperty("loc@test.com", 2);
        var discovery = new PropertyDiscoveryService(
                propertyRepo,
                availabilityService,
                new BasePricingStrategy(),
                List.of(new LocationPropertyFilter(), new MinStarRatingPropertyFilter(),
                        new PriceRangePropertyFilter(), new AmenitiesPropertyFilter()),
                clock
        );
        DateRange dates = new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12));

        assertThat(discovery.search(new PropertySearchCriteria(
                "Bengaluru", "Jayanagar", dates, 2, 1, null, null, null, null
        ))).isEmpty();

        assertThat(discovery.search(new PropertySearchCriteria(
                "Bengaluru", "HSR", dates, 2, 3, null, null, null, null
        ))).isEmpty();
    }

    @Test
    void idempotencyKeysAreScopedPerBookingAndBlankKeyOrMissingHandlerAreRejected() {
        Property prop = onboardMultiRoomProperty("idemscope@test.com", 3);
        String roomId = prop.getRoomTypes().iterator().next().id();
        DateRange dates = new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 11));

        Booking b1 = bookingService.createBooking(new BookingService.CreateBookingCommand(
                prop.getId(), roomId, "A", "a@test.com", dates, 1, 1
        ));
        Booking b2 = bookingService.createBooking(new BookingService.CreateBookingCommand(
                prop.getId(), roomId, "B", "b@test.com", dates, 1, 1
        ));

        // Same idempotency key on two different bookings processes both independently
        var pay1 = paymentService.processPayment(new PaymentService.ProcessPaymentCommand(
                b1.getId(), "shared-key", new UpiPaymentDetails("alice@okicici")
        ));
        var pay2 = paymentService.processPayment(new PaymentService.ProcessPaymentCommand(
                b2.getId(), "shared-key", new UpiPaymentDetails("bob@okicici")
        ));

        assertThat(pay1.idempotentReplay()).isFalse();
        assertThat(pay2.idempotentReplay()).isFalse();
        assertThat(pay1.payment().id()).isNotEqualTo(pay2.payment().id());
        assertThat(pay1.booking().getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(pay2.booking().getStatus()).isEqualTo(BookingStatus.CONFIRMED);

        // Blank idempotency key, too-short UPI VPA, and unregistered payment handler are rejected
        Booking b3 = bookingService.createBooking(new BookingService.CreateBookingCommand(
                prop.getId(), roomId, "C", "c@test.com", dates, 1, 1
        ));
        assertThatThrownBy(() -> paymentService.processPayment(new PaymentService.ProcessPaymentCommand(
                b3.getId(), "   ", new UpiPaymentDetails("charlie@okicici")
        ))).isInstanceOf(ValidationException.class);

        assertThatThrownBy(() -> paymentService.processPayment(new PaymentService.ProcessPaymentCommand(
                b3.getId(), "short-vpa-key", new UpiPaymentDetails("a@okicici")
        ))).isInstanceOf(ValidationException.class);

        assertThatThrownBy(() -> paymentService.processPayment(new PaymentService.ProcessPaymentCommand(
                b3.getId(), "unsupported-handler-key",
                new com.rupeek.hotelbooking.domain.policy.payment.WalletPaymentDetails("PAYTM", "w-1")
        ))).isInstanceOf(ValidationException.class);

        // Card token containing DECLINE triggers failure even with valid last4
        var declined = paymentService.processPayment(new PaymentService.ProcessPaymentCommand(
                b3.getId(), "decline-token-key", new CardPaymentDetails("4242", "VISA", "tok_DECLINE_99")
        ));
        assertThat(declined.payment().status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(declined.booking().getStatus()).isEqualTo(BookingStatus.PAYMENT_FAILED);
    }

    @Test
    void cancellationAfterCheckInPassedReturnsZeroRefundAndDynamicPricingMaintainsExactBreakdownInvariant() {
        TieredTimeBasedCancellationPolicy policy = new TieredTimeBasedCancellationPolicy(ZoneId.of("Asia/Kolkata"));
        Booking confirmed = new Booking(
                "bkg-noshow", "p-1", "rt-1", "Guest", "g@test.com",
                new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12)),
                2, 1,
                new PriceBreakdown(Money.inr(5000), Money.inr(0), Money.inr(5000), "BASE", List.of()),
                NOW
        );
        confirmed.confirmPayment("pay-1", NOW.plusSeconds(10));

        // Cancelled 2 days AFTER check-in date (no-show / post check-in)
        Money refund = policy.calculateRefund(confirmed, Instant.parse("2026-12-12T10:00:00Z"));
        assertThat(refund).isEqualTo(Money.inr(0));

        // Dynamic pricing fractional rounding invariant: base + adjustment == total
        DynamicPricingStrategy dynamic = new DynamicPricingStrategy();
        RoomType oddPriced = new RoomType("rt-odd", "Odd", "", 2, 5, Money.of(new BigDecimal("333.33"), "INR"), Set.of());
        Property prop = new Property(
                "p-odd", "o-1", "Odd Hotel",
                new Location("Goa", "Panjim", "Street 1", "India"),
                3, Set.of(), List.of(oddPriced), NOW
        );
        DateRange weekend = new DateRange(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 13));
        PriceBreakdown breakdown = dynamic.calculatePrice(prop, oddPriced, weekend, 3, 0.85);
        assertThat(breakdown.baseAmount().add(breakdown.dynamicAdjustment())).isEqualTo(breakdown.totalAmount());
        assertThat(breakdown.totalAmount().amount().scale()).isEqualTo(2);
    }

    @Test
    void concurrentDuplicateOwnerRegistrationAllowsOnlyOneWinner() throws Exception {
        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger created = new AtomicInteger();
        AtomicInteger duplicates = new AtomicInteger();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    ownerAndPropertyService.registerOwner(new OwnerAndPropertyService.RegisterOwnerCommand(
                            "Owner " + idx, "RACE@HOTEL.COM", OwnerType.GROUP
                    ));
                    created.incrementAndGet();
                } catch (DuplicateResourceException ex) {
                    duplicates.incrementAndGet();
                }
                return null;
            }));
        }

        ready.await();
        start.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        executor.shutdown();

        assertThat(created.get()).isEqualTo(1);
        assertThat(duplicates.get()).isEqualTo(threads - 1);
    }

    @Test
    void concurrentBookingsOnDifferentRoomTypesInSamePropertyDoNotBlockEachOther() throws Exception {
        Property property = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host", "tworooms@test.com", "Dual Wing Hotel",
                        new Location("Bengaluru", "HSR", "Rd 9", "India"),
                        4, Set.of(),
                        List.of(
                                new OwnerAndPropertyService.RoomTypeSpec("Standard", "", 2, 3, Money.inr(2000), Set.of()),
                                new OwnerAndPropertyService.RoomTypeSpec("Suite", "", 4, 3, Money.inr(6000), Set.of())
                        )
                )
        );
        List<RoomType> types = List.copyOf(property.getRoomTypes());
        String stdId = types.get(0).id();
        String suiteId = types.get(1).id();
        DateRange dates = new DateRange(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 22));

        ExecutorService executor = Executors.newFixedThreadPool(6);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Booking>> futures = new ArrayList<>();

        for (int i = 0; i < 3; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                start.await();
                return bookingService.createBooking(new BookingService.CreateBookingCommand(
                        property.getId(), stdId, "Std " + idx, "s" + idx + "@test.com", dates, 2, 1
                ));
            }));
            futures.add(executor.submit(() -> {
                start.await();
                return bookingService.createBooking(new BookingService.CreateBookingCommand(
                        property.getId(), suiteId, "Suite " + idx, "su" + idx + "@test.com", dates, 3, 1
                ));
            }));
        }

        start.countDown();
        for (Future<Booking> f : futures) {
            assertThat(f.get().getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        }
        executor.shutdown();
    }

    private Property onboardMultiRoomProperty(String email, int totalRooms) {
        return ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host", email, "Edge Test Hotel",
                        new Location("Bengaluru", "HSR", "Sector 1", "India"),
                        4, Set.of(Amenity.WIFI),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec(
                                "Deluxe", "", 2, totalRooms, Money.inr(3000), Set.of(Amenity.AC)
                        ))
                )
        );
    }
}
