package com.rupeek.hotelbooking.domain;

import com.rupeek.hotelbooking.domain.exception.InvalidBookingStateException;
import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.BookingStatus;
import com.rupeek.hotelbooking.domain.model.CancellationDetails;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Location;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.OwnerAccount;
import com.rupeek.hotelbooking.domain.model.OwnerType;
import com.rupeek.hotelbooking.domain.model.PriceBreakdown;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.model.RoomType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DomainValueObjectsAndLifecycleTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Test
    void locationDefaultsCountryAndMatchesCaseInsensitively() {
        Location loc = new Location("  Bengaluru ", " Indiranagar ", "100 Ft Rd", null);
        assertThat(loc.country()).isEqualTo("India");
        assertThat(loc.matchesCity("BENGALURU")).isTrue();
        assertThat(loc.matchesCity("  ")).isTrue();
        assertThat(loc.matchesCity("Mumbai")).isFalse();
        assertThat(loc.matchesLocality("indiranagar")).isTrue();
        assertThat(loc.matchesLocality("Koramangala")).isFalse();

        assertThatThrownBy(() -> new Location(" ", "Loc", "Addr", "India"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new Location("City", "", "Addr", "India"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new Location("City", "Loc", " ", "India"))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void ownerAccountValidatesEmailAndExposesUnmodifiableProperties() {
        OwnerAccount owner = new OwnerAccount("own-1", " Priya ", "PRIYA@Example.COM ", OwnerType.INDIVIDUAL, NOW);
        assertThat(owner.getEmail()).isEqualTo("priya@example.com");
        owner.registerProperty("prop-1");

        assertThat(owner.getPropertyIds()).containsExactly("prop-1");
        assertThatThrownBy(() -> owner.getPropertyIds().add("prop-2"))
                .isInstanceOf(UnsupportedOperationException.class);

        assertThatThrownBy(() -> new OwnerAccount("own-2", "Name", "not-an-email", OwnerType.GROUP, NOW))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new OwnerAccount("own-2", " ", "a@b.com", OwnerType.GROUP, NOW))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void moneyArithmeticGuardsNegativeSubtractionFactorAndPercentageBounds() {
        Money hundred = Money.inr(100);
        Money fifty = Money.inr(50);

        assertThat(hundred.subtract(fifty)).isEqualTo(fifty);
        assertThatThrownBy(() -> fifty.subtract(hundred)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> hundred.multiply(-2)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> hundred.multiply(new BigDecimal("-0.5"))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> hundred.percentage(-1)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> hundred.percentage(101)).isInstanceOf(ValidationException.class);

        Money odd = Money.of(new BigDecimal("100.01"), "INR");
        assertThat(odd.percentage(50)).isEqualTo(Money.of(new BigDecimal("50.01"), "INR"));
    }

    @Test
    void propertyCombinesPropertyAndRoomAmenities() {
        RoomType standard = new RoomType("rt-1", "Standard", "", 2, 2, Money.inr(2000), Set.of(Amenity.AC));
        Property property = new Property(
                "prop-1", "own-1", "City Inn",
                new Location("Pune", "Baner", "High St", "India"),
                4, Set.of(Amenity.WIFI, Amenity.PARKING), List.of(standard), NOW
        );

        assertThat(property.supportsAmenities(Set.of(Amenity.WIFI, Amenity.AC), standard)).isTrue();
        assertThat(property.supportsAmenities(Set.of(Amenity.WIFI, Amenity.POOL), standard)).isFalse();
    }

    @Test
    void bookingStateMachineRejectsEveryIllegalTransitionAndTracksInventoryHold() {
        Booking booking = sampleBooking();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        assertThat(booking.holdsInventory()).isTrue();

        booking.confirmPayment("pay-1", NOW.plusSeconds(60));
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(booking.holdsInventory()).isTrue();

        assertThatThrownBy(() -> booking.confirmPayment("pay-2", NOW.plusSeconds(120)))
                .isInstanceOf(InvalidBookingStateException.class);
        assertThatThrownBy(() -> booking.failPayment("pay-2", NOW.plusSeconds(120)))
                .isInstanceOf(InvalidBookingStateException.class);

        booking.cancel(new CancellationDetails("", NOW.plusSeconds(180), Money.inr(4000), "POLICY"));
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(booking.holdsInventory()).isFalse();
        assertThat(booking.getCancellationDetails().reason()).isEqualTo("Guest requested cancellation");

        assertThatThrownBy(() -> booking.cancel(new CancellationDetails("Again", NOW.plusSeconds(240), Money.inr(0), "POLICY")))
                .isInstanceOf(InvalidBookingStateException.class);

        Booking failed = sampleBooking();
        failed.failPayment("pay-fail", NOW.plusSeconds(30));
        assertThat(failed.getStatus()).isEqualTo(BookingStatus.PAYMENT_FAILED);
        assertThat(failed.holdsInventory()).isFalse();
        assertThatThrownBy(() -> failed.confirmPayment("pay-retry", NOW.plusSeconds(40)))
                .isInstanceOf(InvalidBookingStateException.class);
        assertThatThrownBy(() -> failed.cancel(new CancellationDetails("Cancel", NOW.plusSeconds(50), Money.inr(0), "POLICY")))
                .isInstanceOf(InvalidBookingStateException.class);
    }

    private Booking sampleBooking() {
        PriceBreakdown breakdown = new PriceBreakdown(
                Money.inr(4000), Money.inr(0), Money.inr(4000), "BASE", List.of()
        );
        return new Booking(
                "bkg-1", "prop-1", "rt-1", "Guest", "guest@test.com",
                new DateRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 11)),
                2, 1, breakdown, NOW
        );
    }
}
