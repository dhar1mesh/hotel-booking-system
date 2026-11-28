package com.rupeek.hotelbooking.infrastructure.persistence;

import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.port.PropertyRepository;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryPropertyRepository implements PropertyRepository {

    private final ConcurrentHashMap<String, Property> store = new ConcurrentHashMap<>();

    @Override
    public Property save(Property property) {
        store.put(property.getId(), property);
        return property;
    }

    @Override
    public Optional<Property> findById(String propertyId) {
        return Optional.ofNullable(store.get(propertyId));
    }

    @Override
    public List<Property> findByOwnerId(String ownerId) {
        return store.values().stream()
                .filter(p -> p.getOwnerId().equals(ownerId))
                .toList();
    }

    @Override
    public List<Property> findAllActive() {
        return store.values().stream()
                .filter(Property::isActive)
                .toList();
    }
}
