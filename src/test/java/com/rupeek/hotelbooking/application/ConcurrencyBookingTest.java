package com.rupeek.hotelbooking.application;

import com.rupeek.hotelbooking.domain.exception.InsufficientInventoryException;
import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Location;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.policy.payment.UpiPaymentDetails;
import com.rupeek.hotelbooking.domain.policy.payment.UpiPaymentHandler;
import com.rupeek.hotelbooking.domain.policy.pricing.BasePricingStrategy;
import com.rupeek.hotelbooking.domain.port.PaymentGateway;
import com.rupeek.hotelbooking.infrastructure.concurrency.StripedInventoryLockManager;
import com.rupeek.hotelbooking.infrastructure.gateway.MockPaymentGateway;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryBookingRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryOwnerAccountRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryPaymentRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryPropertyRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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

class ConcurrencyBookingTest {

    @Test
    void concurrentBookingsForSharedInventoryNeverDoubleBook() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
        var ownerRepo = new InMemoryOwnerAccountRepository();
        var propertyRepo = new InMemoryPropertyRepository();
        var bookingRepo = new InMemoryBookingRepository();
        var availabilityService = new InventoryAvailabilityService(bookingRepo);
        var lockManager = new StripedInventoryLockManager();

        var ownerAndPropertyService = new OwnerAndPropertyService(ownerRepo, propertyRepo, clock);
        var bookingService = new BookingService(
                propertyRepo, bookingRepo, availabilityService, lockManager, new BasePricingStrategy(), clock
        );

        int availableRooms = 2;
        Property property = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Concurrent Host", "concurrent@test.com", "Peak Resort",
                        new Location("Goa", "Calangute", "Beach Rd", "India"),
                        4, Set.of(Amenity.WIFI),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec(
                                "Sea View", "", 2, availableRooms, Money.inr(5000), Set.of()
                        ))
                )
        );
        String roomTypeId = property.getRoomTypes().iterator().next().id();
        DateRange overlappingDates = new DateRange(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 22));

        int threads = 16;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger inventoryFailureCount = new AtomicInteger();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    bookingService.createBooking(new BookingService.CreateBookingCommand(
                            property.getId(),
                            roomTypeId,
                            "Guest " + idx,
                            "guest" + idx + "@test.com",
                            overlappingDates,
                            2,
                            1
                    ));
                    successCount.incrementAndGet();
                } catch (InsufficientInventoryException ex) {
                    inventoryFailureCount.incrementAndGet();
                }
                return null;
            }));
        }

        ready.await();
        start.countDown();
        for (Future<?> future : futures) {
            future.get();
        }
        executor.shutdown();

        assertThat(successCount.get()).isEqualTo(availableRooms);
        assertThat(inventoryFailureCount.get()).isEqualTo(threads - availableRooms);
        assertThat(availabilityService.getAvailableRooms(property, property.getRoomType(roomTypeId), overlappingDates))
                .isZero();
    }

    @Test
    void concurrentIdempotentPaymentsChargeGatewayExactlyOnce() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
        var ownerRepo = new InMemoryOwnerAccountRepository();
        var propertyRepo = new InMemoryPropertyRepository();
        var bookingRepo = new InMemoryBookingRepository();
        var paymentRepo = new InMemoryPaymentRepository();
        var availabilityService = new InventoryAvailabilityService(bookingRepo);
        var lockManager = new StripedInventoryLockManager();
        var gatewayCharges = new AtomicInteger();

        PaymentGateway delegate = new MockPaymentGateway();
        PaymentGateway countingGateway = new PaymentGateway() {
            @Override
            public GatewayChargeResponse charge(GatewayChargeRequest request) {
                gatewayCharges.incrementAndGet();
                return delegate.charge(request);
            }

            @Override
            public GatewayRefundResponse refund(GatewayRefundRequest request) {
                return delegate.refund(request);
            }
        };

        var ownerAndPropertyService = new OwnerAndPropertyService(ownerRepo, propertyRepo, clock);
        var bookingService = new BookingService(
                propertyRepo, bookingRepo, availabilityService, lockManager, new BasePricingStrategy(), clock
        );
        var paymentService = new PaymentService(
                bookingRepo, paymentRepo, countingGateway, lockManager, List.of(new UpiPaymentHandler()), clock
        );

        Property property = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host", "payhost@test.com", "Pay Hotel",
                        new Location("Delhi", "Aerocity", "Plot 1", "India"),
                        4, Set.of(Amenity.WIFI),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec("Suite", "", 2, 1, Money.inr(5000), Set.of()))
                )
        );
        String roomTypeId = property.getRoomTypes().iterator().next().id();
        Booking booking = bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomTypeId, "Guest", "g@test.com",
                new DateRange(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 21)), 2, 1
        ));

        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<PaymentService.PaymentOutcome>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                return paymentService.processPayment(new PaymentService.ProcessPaymentCommand(
                        booking.getId(), "same-key-123", new UpiPaymentDetails("guest@okaxis")
                ));
            }));
        }

        ready.await();
        start.countDown();

        List<String> paymentIds = new ArrayList<>();
        for (Future<PaymentService.PaymentOutcome> f : futures) {
            paymentIds.add(f.get().payment().id());
        }
        executor.shutdown();

        assertThat(gatewayCharges.get()).isEqualTo(1);
        assertThat(paymentIds).hasSize(threads);
        assertThat(Set.copyOf(paymentIds)).hasSize(1);
    }
}
