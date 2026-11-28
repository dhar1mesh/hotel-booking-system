package com.rupeek.hotelbooking.domain;

import com.rupeek.hotelbooking.application.BookingService;
import com.rupeek.hotelbooking.application.CancellationService;
import com.rupeek.hotelbooking.application.InventoryAvailabilityService;
import com.rupeek.hotelbooking.application.OwnerAndPropertyService;
import com.rupeek.hotelbooking.application.PaymentService;
import com.rupeek.hotelbooking.domain.exception.PaymentProcessingException;
import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.BookingStatus;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Location;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.model.RoomType;
import com.rupeek.hotelbooking.domain.policy.cancellation.FullRefundCancellationPolicy;
import com.rupeek.hotelbooking.domain.policy.payment.CardPaymentDetails;
import com.rupeek.hotelbooking.domain.policy.payment.CardPaymentHandler;
import com.rupeek.hotelbooking.domain.policy.payment.UpiPaymentDetails;
import com.rupeek.hotelbooking.domain.policy.payment.UpiPaymentHandler;
import com.rupeek.hotelbooking.domain.policy.payment.WalletPaymentDetails;
import com.rupeek.hotelbooking.domain.policy.payment.WalletPaymentHandler;
import com.rupeek.hotelbooking.domain.policy.pricing.BasePricingStrategy;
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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EdgeCaseAndPolicyUnitTest {

    private Clock clock;
    private InMemoryOwnerAccountRepository ownerRepo;
    private InMemoryPropertyRepository propertyRepo;
    private InMemoryBookingRepository bookingRepo;
    private InMemoryPaymentRepository paymentRepo;
    private InventoryAvailabilityService availabilityService;
    private StripedInventoryLockManager lockManager;
    private OwnerAndPropertyService ownerAndPropertyService;
    private BookingService bookingService;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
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
    }

    @Test
    void propertyAndRoomTypeInvariantsRejectInvalidInputs() {
        Location loc = new Location("Pune", "Koregaon Park", "Lane 7", "India");
        RoomType validRoom = new RoomType("rt-1", "Deluxe", "Desc", 2, 3, Money.inr(3000), Set.of(Amenity.AC));

        assertThatThrownBy(() -> new Property("p-1", "o-1", "Hotel", loc, 0, Set.of(), List.of(validRoom), clock.instant()))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new Property("p-1", "o-1", "Hotel", loc, 6, Set.of(), List.of(validRoom), clock.instant()))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new Property("p-1", "o-1", "Hotel", loc, 4, Set.of(), List.of(), clock.instant()))
                .isInstanceOf(ValidationException.class);

        RoomType dupNameRoom = new RoomType("rt-2", "deluxe", "Other", 2, 1, Money.inr(3500), Set.of());
        assertThatThrownBy(() -> new Property("p-1", "o-1", "Hotel", loc, 4, Set.of(), List.of(validRoom, dupNameRoom), clock.instant()))
                .isInstanceOf(ValidationException.class);

        assertThatThrownBy(() -> new RoomType("rt-3", "Suite", "", 0, 1, Money.inr(5000), Set.of()))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new RoomType("rt-3", "Suite", "", 2, 0, Money.inr(5000), Set.of()))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new RoomType("rt-3", "Suite", "", 2, 1, Money.inr(0), Set.of()))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void paymentMethodValidationRejectsMalformedInstruments() {
        CardPaymentHandler cardHandler = new CardPaymentHandler();
        UpiPaymentHandler upiHandler = new UpiPaymentHandler();
        WalletPaymentHandler walletHandler = new WalletPaymentHandler();

        assertThatThrownBy(() -> cardHandler.validate(new CardPaymentDetails("12", "VISA", "tok")))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> cardHandler.validate(new CardPaymentDetails("4242", "", "tok")))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> upiHandler.validate(new UpiPaymentDetails("invalid-vpa")))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> walletHandler.validate(new WalletPaymentDetails("", "acc-1")))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void multiRoomBookingCalculatesTotalAndTracksRemainingInventory() {
        Property property = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host", "multi@test.com", "Multi Room Inn",
                        new Location("Jaipur", "MI Road", "Plot 12", "India"),
                        4, Set.of(Amenity.WIFI),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec("Twin", "", 2, 5, Money.inr(2000), Set.of()))
                )
        );
        RoomType roomType = property.getRoomTypes().iterator().next();
        DateRange dates = new DateRange(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 18)); // 3 nights

        // 4 guests across 2 rooms (each max 2 guests) -> succeeds, total = 2000 * 3 * 2 = 12000
        Booking booking = bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomType.id(), "Family", "fam@test.com", dates, 4, 2
        ));

        assertThat(booking.getRoomCount()).isEqualTo(2);
        assertThat(booking.getTotalAmount()).isEqualTo(Money.inr(12000));
        assertThat(availabilityService.getAvailableRooms(property, roomType, dates)).isEqualTo(3);
    }

    @Test
    void cancellingUnpaidBookingIssuesZeroRefundWithoutCallingGatewayAndReleasesHold() {
        AtomicBoolean refundCalled = new AtomicBoolean(false);
        PaymentGateway spyGateway = new PaymentGateway() {
            private final MockPaymentGateway delegate = new MockPaymentGateway();

            @Override
            public GatewayChargeResponse charge(GatewayChargeRequest request) {
                return delegate.charge(request);
            }

            @Override
            public GatewayRefundResponse refund(GatewayRefundRequest request) {
                refundCalled.set(true);
                return delegate.refund(request);
            }
        };

        var cancellationService = new CancellationService(
                bookingRepo, paymentRepo, spyGateway, new FullRefundCancellationPolicy(), lockManager, clock
        );

        Property property = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host", "unpaid@test.com", "Unpaid Stay",
                        new Location("Goa", "Anjuna", "Road 1", "India"),
                        3, Set.of(),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec("Standard", "", 2, 1, Money.inr(3000), Set.of()))
                )
        );
        RoomType roomType = property.getRoomTypes().iterator().next();
        DateRange dates = new DateRange(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 16));

        Booking unpaid = bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomType.id(), "Guest", "g@test.com", dates, 1, 1
        ));
        assertThat(availabilityService.getAvailableRooms(property, roomType, dates)).isZero();

        Booking cancelled = cancellationService.cancelBooking(
                new CancellationService.CancelBookingCommand(unpaid.getId(), "Never paid")
        );

        assertThat(cancelled.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.getCancellationDetails().refundAmount()).isEqualTo(Money.inr(0));
        assertThat(refundCalled.get()).isFalse();
        assertThat(availabilityService.getAvailableRooms(property, roomType, dates)).isEqualTo(1);
    }

    @Test
    void refundGatewayFailureLeavesBookingConfirmedAndThrowsPaymentProcessingException() {
        PaymentGateway refundFailingGateway = new PaymentGateway() {
            @Override
            public GatewayChargeResponse charge(GatewayChargeRequest request) {
                return new GatewayChargeResponse(true, "REFUND_FAIL_TXN_1", null);
            }

            @Override
            public GatewayRefundResponse refund(GatewayRefundRequest request) {
                return new MockPaymentGateway().refund(request);
            }
        };

        var paymentService = new PaymentService(
                bookingRepo, paymentRepo, refundFailingGateway, lockManager, List.of(new UpiPaymentHandler()), clock
        );
        var cancellationService = new CancellationService(
                bookingRepo, paymentRepo, refundFailingGateway, new FullRefundCancellationPolicy(), lockManager, clock
        );

        Property property = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host", "reffail@test.com", "Ref Fail Stay",
                        new Location("Goa", "Baga", "Road 2", "India"),
                        4, Set.of(),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec("Deluxe", "", 2, 1, Money.inr(4000), Set.of()))
                )
        );
        RoomType roomType = property.getRoomTypes().iterator().next();
        DateRange dates = new DateRange(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 21));

        Booking booking = bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomType.id(), "Guest", "g@test.com", dates, 2, 1
        ));
        paymentService.processPayment(new PaymentService.ProcessPaymentCommand(
                booking.getId(), "idem-ok", new UpiPaymentDetails("guest@okicici")
        ));

        assertThatThrownBy(() -> cancellationService.cancelBooking(
                new CancellationService.CancelBookingCommand(booking.getId(), "Cancel")
        )).isInstanceOf(PaymentProcessingException.class);

        assertThat(bookingService.getBooking(booking.getId()).getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }
}
