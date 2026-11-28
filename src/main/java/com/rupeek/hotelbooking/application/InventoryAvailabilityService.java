package com.rupeek.hotelbooking.application;

import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.model.RoomType;
import com.rupeek.hotelbooking.domain.port.BookingRepository;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes per-night room inventory availability over a requested date range.
 */
public class InventoryAvailabilityService {

    private final BookingRepository bookingRepository;

    public InventoryAvailabilityService(BookingRepository bookingRepository) {
        this.bookingRepository = bookingRepository;
    }

    /**
     * Returns the minimum number of unbooked rooms across every night in {@code dateRange}.
     */
    public int getAvailableRooms(Property property, RoomType roomType, DateRange dateRange) {
        List<Booking> activeOverlaps = bookingRepository.findInventoryHoldingBookings(
                property.getId(),
                roomType.id(),
                dateRange
        );
        if (activeOverlaps.isEmpty()) {
            return roomType.totalRooms();
        }

        Map<LocalDate, Integer> bookedPerNight = new HashMap<>();
        for (Booking booking : activeOverlaps) {
            for (LocalDate night : booking.getDateRange().eachNight()) {
                if (!night.isBefore(dateRange.checkIn()) && night.isBefore(dateRange.checkOut())) {
                    bookedPerNight.merge(night, booking.getRoomCount(), Integer::sum);
                }
            }
        }

        int maxBookedOnAnyNight = bookedPerNight.values().stream()
                .mapToInt(Integer::intValue)
                .max()
                .orElse(0);

        return Math.max(0, roomType.totalRooms() - maxBookedOnAnyNight);
    }

    public double getOccupancyRatio(Property property, RoomType roomType, DateRange dateRange) {
        int available = getAvailableRooms(property, roomType, dateRange);
        int booked = Math.max(0, roomType.totalRooms() - available);
        return Math.min(1.0, (double) booked / roomType.totalRooms());
    }
}
