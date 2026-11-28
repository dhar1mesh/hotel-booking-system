package com.rupeek.hotelbooking.domain.exception;

/**
 * Raised when attempting to register a duplicate entity where uniqueness is required.
 */
public class DuplicateResourceException extends DomainException {

    public DuplicateResourceException(String message) {
        super("DUPLICATE_RESOURCE", message);
    }
}
