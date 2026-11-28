package com.rupeek.hotelbooking.domain.model;

import com.rupeek.hotelbooking.domain.exception.ValidationException;

/**
 * Physical location value object for a property.
 */
public record Location(String city, String locality, String address, String country) {

    public Location {
        city = requireText(city, "City");
        locality = requireText(locality, "Locality");
        address = requireText(address, "Address");
        country = (country == null || country.isBlank()) ? "India" : country.trim();
    }

    public boolean matchesCity(String targetCity) {
        return targetCity == null || targetCity.isBlank()
                || city.equalsIgnoreCase(targetCity.trim());
    }

    public boolean matchesLocality(String targetLocality) {
        return targetLocality == null || targetLocality.isBlank()
                || locality.equalsIgnoreCase(targetLocality.trim());
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(field + " must not be blank");
        }
        return value.trim();
    }
}
