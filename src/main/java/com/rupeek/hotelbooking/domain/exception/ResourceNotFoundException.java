package com.rupeek.hotelbooking.domain.exception;

/**
 * Raised when a requested domain aggregate or entity does not exist.
 */
public class ResourceNotFoundException extends DomainException {

    public ResourceNotFoundException(String resourceType, String id) {
        super("RESOURCE_NOT_FOUND", "%s not found with id: %s".formatted(resourceType, id));
    }
}
