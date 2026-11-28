package com.rupeek.hotelbooking.domain.port;

import com.rupeek.hotelbooking.domain.model.Property;

import java.util.List;
import java.util.Optional;

public interface PropertyRepository {

    Property save(Property property);

    Optional<Property> findById(String propertyId);

    List<Property> findByOwnerId(String ownerId);

    List<Property> findAllActive();
}
