package com.rupeek.hotelbooking.domain.port;

import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.DateRange;

import java.util.List;
import java.util.Optional;

public interface BookingRepository {

    Booking save(Booking booking);

    Optional<Booking> findById(String bookingId);

    List<Booking> findByPropertyId(String propertyId);

    List<Booking> findInventoryHoldingBookings(String propertyId, String roomTypeId, DateRange dateRange);
}
