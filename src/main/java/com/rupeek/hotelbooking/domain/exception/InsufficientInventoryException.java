package com.rupeek.hotelbooking.domain.exception;

/**
 * Raised when requested room inventory is unavailable for the requested date range.
 */
public class InsufficientInventoryException extends DomainException {

    public InsufficientInventoryException(String message) {
        super("INSUFFICIENT_INVENTORY", message);
    }
}
