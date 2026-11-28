package com.rupeek.hotelbooking.application;

import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Location;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.policy.cancellation.FullRefundCancellationPolicy;
import com.rupeek.hotelbooking.domain.policy.pricing.BasePricingStrategy;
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

import static org.assertj.core.api.Assertions.assertThat;

class ConcurrencyEdgeCasesTest {

    @Test
    void concurrentNonOverlappingBookingsOnSingleRoomAllSucceed() throws Exception {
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

        Property property = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host", "nonoverlap@test.com", "Single Room Villa",
                        new Location("Coorg", "Madikeri", "Hill Top", "India"),
                        4, Set.of(Amenity.WIFI),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec("Cabin", "", 2, 1, Money.inr(4500), Set.of()))
                )
        );
        String roomTypeId = property.getRoomTypes().iterator().next().id();

        int threads = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Booking>> futures = new ArrayList<>();

        LocalDate baseDate = LocalDate.of(2026, 12, 10);
        for (int i = 0; i < threads; i++) {
            final int dayOffset = i;
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                return bookingService.createBooking(new BookingService.CreateBookingCommand(
                        property.getId(),
                        roomTypeId,
                        "Guest " + dayOffset,
                        "g" + dayOffset + "@test.com",
                        new DateRange(baseDate.plusDays(dayOffset), baseDate.plusDays(dayOffset + 1)),
                        2,
                        1
                ));
            }));
        }

        ready.await();
        start.countDown();

        List<Booking> bookings = new ArrayList<>();
        for (Future<Booking> future : futures) {
            bookings.add(future.get());
        }
        executor.shutdown();

        assertThat(bookings).hasSize(threads);
        assertThat(bookingService.listBookingsForProperty(property.getId())).hasSize(threads);
    }

    @Test
    void concurrentCancellationsAndBookingsMaintainInventoryConsistency() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
        var ownerRepo = new InMemoryOwnerAccountRepository();
        var propertyRepo = new InMemoryPropertyRepository();
        var bookingRepo = new InMemoryBookingRepository();
        var paymentRepo = new InMemoryPaymentRepository();
        var availabilityService = new InventoryAvailabilityService(bookingRepo);
        var lockManager = new StripedInventoryLockManager();
        var ownerAndPropertyService = new OwnerAndPropertyService(ownerRepo, propertyRepo, clock);
        var bookingService = new BookingService(
                propertyRepo, bookingRepo, availabilityService, lockManager, new BasePricingStrategy(), clock
        );
        var cancellationService = new CancellationService(
                bookingRepo, paymentRepo, new MockPaymentGateway(), new FullRefundCancellationPolicy(), lockManager, clock
        );

        Property property = ownerAndPropertyService.onboardStandaloneProperty(
                new OwnerAndPropertyService.OnboardStandalonePropertyCommand(
                        "Host", "race@test.com", "Race Hotel",
                        new Location("Goa", "Candolim", "Main Rd", "India"),
                        4, Set.of(),
                        List.of(new OwnerAndPropertyService.RoomTypeSpec("Std", "", 2, 1, Money.inr(3000), Set.of()))
                )
        );
        String roomTypeId = property.getRoomTypes().iterator().next().id();
        DateRange dates = new DateRange(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 17));

        Booking initial = bookingService.createBooking(new BookingService.CreateBookingCommand(
                property.getId(), roomTypeId, "Initial", "init@test.com", dates, 2, 1
        ));

        ExecutorService executor = Executors.newFixedThreadPool(4);
        CountDownLatch start = new CountDownLatch(1);
        Future<?> cancelFuture = executor.submit(() -> {
            start.await();
            return cancellationService.cancelBooking(
                    new CancellationService.CancelBookingCommand(initial.getId(), "Free up")
            );
        });
        List<Future<Boolean>> bookFutures = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            bookFutures.add(executor.submit(() -> {
                start.await();
                try {
                    bookingService.createBooking(new BookingService.CreateBookingCommand(
                            property.getId(), roomTypeId, "Racer " + idx, "r" + idx + "@test.com", dates, 2, 1
                    ));
                    return true;
                } catch (Exception ex) {
                    return false;
                }
            }));
        }

        start.countDown();
        cancelFuture.get();
        int successfulNewBookings = 0;
        for (Future<Boolean> bf : bookFutures) {
            if (bf.get()) {
                successfulNewBookings++;
            }
        }
        executor.shutdown();

        // At most 1 of the racers can succeed (0 if all raced before cancel, 1 if at least one raced after cancel)
        assertThat(successfulNewBookings).isBetween(0, 1);
        int remaining = availabilityService.getAvailableRooms(property, property.getRoomType(roomTypeId), dates);
        assertThat(remaining).isEqualTo(1 - successfulNewBookings);
    }
}
