package com.rupeek.hotelbooking.domain.model;

import com.rupeek.hotelbooking.domain.exception.ValidationException;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Represents a property owner account capable of owning one (standalone) or multiple (group/chain) properties.
 * A standalone property is naturally modeled as an {@link OwnerAccount} with a single property.
 */
public class OwnerAccount {

    private final String id;
    private final String name;
    private final String email;
    private final OwnerType type;
    private final Set<String> propertyIds = new LinkedHashSet<>();
    private final Instant createdAt;

    public OwnerAccount(String id, String name, String email, OwnerType type, Instant createdAt) {
        if (id == null || id.isBlank()) {
            throw new ValidationException("Owner id must not be blank");
        }
        if (name == null || name.isBlank()) {
            throw new ValidationException("Owner name must not be blank");
        }
        if (email == null || email.isBlank() || !email.contains("@")) {
            throw new ValidationException("Valid owner email is required");
        }
        this.id = id.trim();
        this.name = name.trim();
        this.email = email.trim().toLowerCase();
        this.type = Objects.requireNonNullElse(type, OwnerType.INDIVIDUAL);
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    public synchronized void registerProperty(String propertyId) {
        if (propertyId == null || propertyId.isBlank()) {
            throw new ValidationException("Property id must not be blank");
        }
        this.propertyIds.add(propertyId);
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public OwnerType getType() {
        return type;
    }

    public synchronized Set<String> getPropertyIds() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(propertyIds));
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
