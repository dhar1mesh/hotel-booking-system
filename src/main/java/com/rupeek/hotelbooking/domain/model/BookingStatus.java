package com.rupeek.hotelbooking.domain.model;

/**
 * Explicit booking lifecycle states and their domain semantics.
 */
public enum BookingStatus {
    PENDING_PAYMENT(true, true),
    CONFIRMED(true, true),
    PAYMENT_FAILED(false, false),
    CANCELLED(false, false);

    private final boolean holdsInventory;
    private final boolean cancellable;

    BookingStatus(boolean holdsInventory, boolean cancellable) {
        this.holdsInventory = holdsInventory;
        this.cancellable = cancellable;
    }

    /**
     * Whether bookings in this state currently hold room inventory against overlapping dates.
     */
    public boolean holdsInventory() {
        return holdsInventory;
    }

    /**
     * Whether a booking in this state can transition to {@link #CANCELLED}.
     */
    public boolean isCancellable() {
        return cancellable;
    }
}
