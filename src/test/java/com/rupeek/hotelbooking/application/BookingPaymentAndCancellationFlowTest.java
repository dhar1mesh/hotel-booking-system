package com.rupeek.hotelbooking.application;

import com.rupeek.hotelbooking.domain.exception.InsufficientInventoryException;
import com.rupeek.hotelbooking.domain.exception.InvalidBookingStateException;
import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.BookingStatus;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Location;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.PaymentStatus;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.policy.cancellation.TieredTimeBasedCancellationPolicy;
import com.rupeek.hotelbooking.domain.policy.payment.CardPaymentDetails;
import com.rupeek.hotelbooking.domain.policy.payment.CardPaymentHandler;
import com.rupeek.hotelbooking.domain.policy.payment.UpiPaymentDetails;
import com.rupeek.hotelbooking.domain.policy.payment.UpiPaymentHandler;
import com.rupeek.hotelbooking.domain.policy.payment.WalletPaymentDetails;
import com.rupeek.hotelbooking.domain.policy.payment.WalletPaymentHandler;
import com.rupeek.hotelbooking.domain.policy.pricing.BasePricingStrategy;
import com.rupeek.hotelbooking.domain.policy.pricing.DynamicPricingStrategy;
import com.rupeek.hotelbooking.domain.port.PaymentGateway;
import com.rupeek.hotelbooking.infrastructure.concurrency.StripedInventoryLockManager;
import com.rupeek.hotelbooking.infrastructure.gateway.MockPaymentGateway;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryBookingRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryOwnerAccountRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryPaymentRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryPropertyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingPaymentAndCancellationFlowTest {

    private MutableClock clock;
    private InMemoryPropertyRepository propertyRepo;
    private InMemoryBookingRepository bookingRepo;
    private InMemoryPaymentRepository paymentRepo;
    private InventoryAvailabilityService availabilityService;
    private OwnerAndPropertyService ownerAndPropertyService;
    private BookingService bookingService;
    private PaymentService paymentService;
    private CancellationService cancellationService;
    private AtomicInteger gatewayChargeCount;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-01T08:00:00Z"));
        var ownerRepo = new InMemoryOwnerAccountRepository();
        propertyRepo = new InMemoryPropertyRepository();
        bookingRepo = new InMemoryBookingRepository();
        paymentRepo = new InMemoryPaymentRepository();
        availabilityService = new InventoryAvailabilityService(bookingRepo);
        var lockManager = new StripedInventoryLockManager();
        gatewayChargeCount = new AtomicInteger();

        PaymentGateway delegateGateway = new MockPaymentGateway();
        PaymentGateway countingGateway = new PaymentGateway() {
            @Override
            public GatewayChargeResponse charge(GatewayChargeRequest request) {
                gatewayChargeCount.incrementAndGet();
                return delegateGateway.charge(request);
            }

            @Override
            public GatewayRefundResponse refund(GatewayRefundRequest request) {
                return delegateGateway.refund(request);
            }
        };

        ownerAndPropertyService = new OwnerAndPropertyService(ownerRepo, propertyRepo, clock);
        bookingService = new BookingService(
                propertyRepo, bookingRepo, availabilityService, lockManager, new BasePricingStrategy(), clock
        );
        paymentService = new PaymentService(
                bookingRepo, paymentRepo, countingGateway, lockManager,
                List.of(new CardPaymentHandler(), new UpiPaymentHandler(), new WalletPaymentHandler()),
                clock
        );
        cancellationService = new CancellationService(
                bookingRepo, paymentRepo, countingGateway,
                new TieredTimeBasedCancellationPolicy(ZoneOffset.UTC),
                lockManager,
                clock
        );
    }

    @Test
    void fullBookingPaymentIdempotencyAndCancellationReleasesInventory() {
        Property property = onboardSingleRoomProperty(1);
        String roomTypeId = property.getRoomTypes().iterator().next().id();
        DateRange dates = new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12));

        Booking booking = bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomTypeId, "Alice", "alice@test.com", dates, 2, 1
        ));
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        assertThat(booking.getTotalAmount()).isEqualTo(Money.inr(8000));

        // Second booking for overlapping dates must be rejected while held
        assertThatThrownBy(() -> bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomTypeId, "Bob", "bob@test.com", dates, 1, 1
        ))).isInstanceOf(InsufficientInventoryException.class);

        // Pay via UPI with idempotency key
        PaymentService.PaymentOutcome firstPay = paymentService.processPayment(
                new PaymentService.ProcessPaymentCommand(booking.getId(), "idem-1", new UpiPaymentDetails("alice@okicici"))
        );
        assertThat(firstPay.payment().status()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(firstPay.booking().getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(firstPay.idempotentReplay()).isFalse();
        assertThat(gatewayChargeCount.get()).isEqualTo(1);

        // Retry with same idempotency key -> replay without double charge
        PaymentService.PaymentOutcome replayPay = paymentService.processPayment(
                new PaymentService.ProcessPaymentCommand(booking.getId(), "idem-1", new UpiPaymentDetails("alice@okicici"))
        );
        assertThat(replayPay.idempotentReplay()).isTrue();
        assertThat(replayPay.payment().id()).isEqualTo(firstPay.payment().id());
        assertThat(gatewayChargeCount.get()).isEqualTo(1);

        // Paying again with a DIFFERENT idempotency key on CONFIRMED booking fails
        assertThatThrownBy(() -> paymentService.processPayment(
                new PaymentService.ProcessPaymentCommand(booking.getId(), "idem-2", new WalletPaymentDetails("PAYTM", "w1"))
        )).isInstanceOf(InvalidBookingStateException.class);

        // Cancel >= 48 hours before check-in -> 100% refund & inventory released
        Booking cancelled = cancellationService.cancelBooking(
                new CancellationService.CancelBookingCommand(booking.getId(), "Change of plans")
        );
        assertThat(cancelled.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.getCancellationDetails().refundAmount()).isEqualTo(Money.inr(8000));

        // Double cancel rejected
        assertThatThrownBy(() -> cancellationService.cancelBooking(
                new CancellationService.CancelBookingCommand(booking.getId(), "Retry")
        )).isInstanceOf(InvalidBookingStateException.class);

        // Inventory is now bookable again
        Booking rebooked = bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomTypeId, "Bob", "bob@test.com", dates, 1, 1
        ));
        assertThat(rebooked.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
    }

    @Test
    void failedPaymentTransitionsToPaymentFailedAndReleasesInventory() {
        Property property = onboardSingleRoomProperty(1);
        String roomTypeId = property.getRoomTypes().iterator().next().id();
        DateRange dates = new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12));

        Booking booking = bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomTypeId, "Charlie", "charlie@test.com", dates, 2, 1
        ));

        PaymentService.PaymentOutcome outcome = paymentService.processPayment(
                new PaymentService.ProcessPaymentCommand(
                        booking.getId(), "idem-fail", new CardPaymentDetails("0000", "VISA", "tok_DECLINE")
                )
        );
        assertThat(outcome.payment().status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(outcome.booking().getStatus()).isEqualTo(BookingStatus.PAYMENT_FAILED);

        // Inventory is released immediately so another guest can book
        Booking nextBooking = bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomTypeId, "Dana", "dana@test.com", dates, 2, 1
        ));
        assertThat(nextBooking.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
    }

    @Test
    void tieredCancellationPolicyApplies50PercentAndZeroPercentTiers() {
        Property property = onboardSingleRoomProperty(2);
        String roomTypeId = property.getRoomTypes().iterator().next().id();
        DateRange dates = new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12));

        Booking b1 = bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomTypeId, "Guest1", "g1@test.com", dates, 2, 1
        ));
        paymentService.processPayment(new PaymentService.ProcessPaymentCommand(
                b1.getId(), "k1", new WalletPaymentDetails("AMAZON_PAY", "user-123")
        ));

        // 30 hours before 2026-12-10T14:00Z -> 2026-12-09T08:00Z -> 50% refund
        clock.setInstant(Instant.parse("2026-12-09T08:00:00Z"));
        Booking c1 = cancellationService.cancelBooking(new CancellationService.CancelBookingCommand(b1.getId(), "Late"));
        assertThat(c1.getCancellationDetails().refundAmount()).isEqualTo(Money.inr(4000));

        Booking b2 = bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomTypeId, "Guest2", "g2@test.com", dates, 2, 1
        ));
        paymentService.processPayment(new PaymentService.ProcessPaymentCommand(
                b2.getId(), "k2", new CardPaymentDetails("4242", "VISA", "tok_ok")
        ));

        // 10 hours before 2026-12-10T14:00Z -> 2026-12-10T04:00Z -> 0% refund
        clock.setInstant(Instant.parse("2026-12-10T04:00:00Z"));
        Booking c2 = cancellationService.cancelBooking(new CancellationService.CancelBookingCommand(b2.getId(), "Very late"));
        assertThat(c2.getCancellationDetails().refundAmount()).isEqualTo(Money.inr(0));
    }

    @Test
    void dynamicPricingAppliesWeekendAndHighOccupancyMultipliers() {
        Property property = onboardSingleRoomProperty(2);
        var roomType = property.getRoomTypes().iterator().next();
        // 2026-12-11 is Friday, 2026-12-12 is Saturday (2 weekend nights)
        DateRange weekend = new DateRange(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 13));

        DynamicPricingStrategy dynamicPricing = new DynamicPricingStrategy();
        var breakdown = dynamicPricing.calculatePrice(property, roomType, weekend, 1, 0.75);

        // Base: 4000 * 2 = 8000
        // Each night: 4000 * 1.20 = 4800 -> * 1.15 = 5520 -> 2 nights = 11040
        assertThat(breakdown.baseAmount()).isEqualTo(Money.inr(8000));
        assertThat(breakdown.totalAmount()).isEqualTo(Money.inr(11040));
        assertThat(breakdown.dynamicAdjustment()).isEqualTo(Money.inr(3040));
    }

    @Test
    void guestCountExceedingCapacityIsRejected() {
        Property property = onboardSingleRoomProperty(1);
        String roomTypeId = property.getRoomTypes().iterator().next().id();
        DateRange dates = new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12));

        assertThatThrownBy(() -> bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomTypeId, "Group", "grp@test.com", dates, 5, 1
        ))).isInstanceOf(ValidationException.class);
    }

    private Property onboardSingleRoomProperty(int totalRooms) {
        return ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Owner", "owner-" + System.nanoTime() + "@test.com",
                        "Test Stay",
                        new Location("Bengaluru", "HSR", "Sector 2", "India"),
                        4,
                        Set.of(Amenity.WIFI),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec(
                                "Deluxe", "Standard deluxe", 2, totalRooms, Money.inr(4000), Set.of(Amenity.AC)
                        ))
                )
        );
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void setInstant(Instant instant) {
            this.current = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
