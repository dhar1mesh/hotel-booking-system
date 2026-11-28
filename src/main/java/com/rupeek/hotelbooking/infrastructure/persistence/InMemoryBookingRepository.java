package com.rupeek.hotelbooking.infrastructure.persistence;

import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.port.BookingRepository;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryBookingRepository implements BookingRepository {

    private final ConcurrentHashMap<String, Booking> store = new ConcurrentHashMap<>();

    @Override
    public Booking save(Booking booking) {
        store.put(booking.getId(), booking);
        return booking;
    }

    @Override
    public Optional<Booking> findById(String bookingId) {
        return Optional.ofNullable(store.get(bookingId));
    }

    @Override
    public List<Booking> findByPropertyId(String propertyId) {
        return store.values().stream()
                .filter(b -> b.getPropertyId().equals(propertyId))
                .toList();
    }

    @Override
    public List<Booking> findInventoryHoldingBookings(String propertyId, String roomTypeId, DateRange dateRange) {
        return store.values().stream()
                .filter(b -> b.getPropertyId().equals(propertyId))
                .filter(b -> b.getRoomTypeId().equals(roomTypeId))
                .filter(Booking::holdsInventory)
                .filter(b -> b.overlaps(dateRange))
                .toList();
    }
}
