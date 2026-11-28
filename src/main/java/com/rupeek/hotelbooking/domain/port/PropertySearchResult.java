package com.rupeek.hotelbooking.domain.port;

import com.rupeek.hotelbooking.domain.model.Property;

import java.util.List;

/**
 * Discovery result pairing a property with its matching available room options.
 */
public record PropertySearchResult(
        Property property,
        List<AvailableRoomOption> availableRoomOptions
) {
}
