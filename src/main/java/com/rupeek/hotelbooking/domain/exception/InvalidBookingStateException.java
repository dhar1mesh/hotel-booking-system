package com.rupeek.hotelbooking.domain.exception;

/**
 * Raised when an operation is illegal for the current booking lifecycle state.
 */
public class InvalidBookingStateException extends DomainException {

    public InvalidBookingStateException(String message) {
        super("INVALID_BOOKING_STATE", message);
    }
}
