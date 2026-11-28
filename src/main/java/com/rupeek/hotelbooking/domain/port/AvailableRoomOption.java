package com.rupeek.hotelbooking.domain.port;

import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.PriceBreakdown;
import com.rupeek.hotelbooking.domain.model.RoomType;

/**
 * Represents a room type within a property that meets guest capacity and date availability.
 */
public record AvailableRoomOption(
        RoomType roomType,
        int availableRooms,
        PriceBreakdown priceBreakdown,
        Money effectivePricePerNight
) {
}
