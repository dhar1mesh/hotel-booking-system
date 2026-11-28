package com.rupeek.hotelbooking.domain.model;

import com.rupeek.hotelbooking.domain.exception.InvalidBookingStateException;
import com.rupeek.hotelbooking.domain.exception.ValidationException;

import java.time.Instant;
import java.util.Objects;

/**
 * Booking aggregate root enforcing valid lifecycle state transitions.
 */
public class Booking {

    private final String id;
    private final String propertyId;
    private final String roomTypeId;
    private final String guestName;
    private final String guestEmail;
    private final DateRange dateRange;
    private final int guestCount;
    private final int roomCount;
    private final PriceBreakdown priceBreakdown;
    private final Instant createdAt;

    private BookingStatus status;
    private String paymentId;
    private CancellationDetails cancellationDetails;
    private Instant updatedAt;

    public Booking(
            String id,
            String propertyId,
            String roomTypeId,
            String guestName,
            String guestEmail,
            DateRange dateRange,
            int guestCount,
            int roomCount,
            PriceBreakdown priceBreakdown,
            Instant createdAt
    ) {
        if (id == null || id.isBlank()) {
            throw new ValidationException("Booking id must not be blank");
        }
        if (propertyId == null || propertyId.isBlank()) {
            throw new ValidationException("Property id must not be blank");
        }
        if (roomTypeId == null || roomTypeId.isBlank()) {
            throw new ValidationException("Room type id must not be blank");
        }
        if (guestName == null || guestName.isBlank()) {
            throw new ValidationException("Guest name must not be blank");
        }
        if (guestEmail == null || guestEmail.isBlank() || !guestEmail.contains("@")) {
            throw new ValidationException("Valid guest email is required");
        }
        if (guestCount <= 0) {
            throw new ValidationException("Guest count must be at least 1");
        }
        if (roomCount <= 0) {
            throw new ValidationException("Room count must be at least 1");
        }
        this.id = id.trim();
        this.propertyId = propertyId.trim();
        this.roomTypeId = roomTypeId.trim();
        this.guestName = guestName.trim();
        this.guestEmail = guestEmail.trim().toLowerCase();
        this.dateRange = Objects.requireNonNull(dateRange, "DateRange must not be null");
        this.guestCount = guestCount;
        this.roomCount = roomCount;
        this.priceBreakdown = Objects.requireNonNull(priceBreakdown, "PriceBreakdown must not be null");
        this.status = BookingStatus.PENDING_PAYMENT;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.updatedAt = createdAt;
    }

    public synchronized void confirmPayment(String paymentId, Instant now) {
        if (status != BookingStatus.PENDING_PAYMENT) {
            throw new InvalidBookingStateException(
                    "Cannot confirm payment for booking %s in state %s".formatted(id, status)
            );
        }
        this.paymentId = Objects.requireNonNull(paymentId, "paymentId must not be null");
        this.status = BookingStatus.CONFIRMED;
        this.updatedAt = Objects.requireNonNull(now, "now must not be null");
    }

    public synchronized void failPayment(String paymentId, Instant now) {
        if (status != BookingStatus.PENDING_PAYMENT) {
            throw new InvalidBookingStateException(
                    "Cannot mark payment failed for booking %s in state %s".formatted(id, status)
            );
        }
        this.paymentId = Objects.requireNonNull(paymentId, "paymentId must not be null");
        this.status = BookingStatus.PAYMENT_FAILED;
        this.updatedAt = Objects.requireNonNull(now, "now must not be null");
    }

    public synchronized void cancel(CancellationDetails details) {
        if (!status.isCancellable()) {
            throw new InvalidBookingStateException(
                    "Cannot cancel booking %s in state %s".formatted(id, status)
            );
        }
        this.cancellationDetails = Objects.requireNonNull(details, "CancellationDetails must not be null");
        this.status = BookingStatus.CANCELLED;
        this.updatedAt = details.cancelledAt();
    }

    public synchronized boolean holdsInventory() {
        return status.holdsInventory();
    }

    public boolean overlaps(DateRange requestedRange) {
        return dateRange.overlaps(requestedRange);
    }

    public Money getTotalAmount() {
        return priceBreakdown.totalAmount();
    }

    public String getId() {
        return id;
    }

    public String getPropertyId() {
        return propertyId;
    }

    public String getRoomTypeId() {
        return roomTypeId;
    }

    public String getGuestName() {
        return guestName;
    }

    public String getGuestEmail() {
        return guestEmail;
    }

    public DateRange getDateRange() {
        return dateRange;
    }

    public int getGuestCount() {
        return guestCount;
    }

    public int getRoomCount() {
        return roomCount;
    }

    public PriceBreakdown getPriceBreakdown() {
        return priceBreakdown;
    }

    public synchronized BookingStatus getStatus() {
        return status;
    }

    public synchronized String getPaymentId() {
        return paymentId;
    }

    public synchronized CancellationDetails getCancellationDetails() {
        return cancellationDetails;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public synchronized Instant getUpdatedAt() {
        return updatedAt;
    }
}
