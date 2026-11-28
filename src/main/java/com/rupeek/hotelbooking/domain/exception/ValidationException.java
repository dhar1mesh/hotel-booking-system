package com.rupeek.hotelbooking.domain.exception;

/**
 * Raised when domain inputs or value-object invariants are invalid.
 */
public class ValidationException extends DomainException {

    public ValidationException(String message) {
        super("VALIDATION_ERROR", message);
    }
}
