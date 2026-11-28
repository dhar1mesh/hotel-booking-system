package com.rupeek.hotelbooking.application;

import com.rupeek.hotelbooking.domain.exception.InsufficientInventoryException;
import com.rupeek.hotelbooking.domain.exception.ResourceNotFoundException;
import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.PriceBreakdown;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.model.RoomType;
import com.rupeek.hotelbooking.domain.port.BookingRepository;
import com.rupeek.hotelbooking.domain.port.InventoryLockManager;
import com.rupeek.hotelbooking.domain.port.PricingStrategy;
import com.rupeek.hotelbooking.domain.port.PropertyRepository;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Handles booking creation with per-room-type concurrency locking to prevent double-booking.
 */
public class BookingService {

    private final PropertyRepository propertyRepository;
    private final BookingRepository bookingRepository;
    private final InventoryAvailabilityService availabilityService;
    private final InventoryLockManager lockManager;
    private final PricingStrategy pricingStrategy;
    private final Clock clock;

    public BookingService(
            PropertyRepository propertyRepository,
            BookingRepository bookingRepository,
            InventoryAvailabilityService availabilityService,
            InventoryLockManager lockManager,
            PricingStrategy pricingStrategy,
            Clock clock
    ) {
        this.propertyRepository = propertyRepository;
        this.bookingRepository = bookingRepository;
        this.availabilityService = availabilityService;
        this.lockManager = lockManager;
        this.pricingStrategy = pricingStrategy;
        this.clock = clock;
    }

    public Booking createBooking(CreateBookingCommand command) {
        if (command.dateRange().checkIn().isBefore(LocalDate.now(clock))) {
            throw new ValidationException("Booking check-in date cannot be in the past");
        }
        if (command.roomCount() <= 0) {
            throw new ValidationException("Room count must be at least 1");
        }
        if (command.guestCount() <= 0) {
            throw new ValidationException("Guest count must be at least 1");
        }

        Property property = propertyRepository.findById(command.propertyId())
                .orElseThrow(() -> new ResourceNotFoundException("Property", command.propertyId()));
        if (!property.isActive()) {
            throw new ValidationException("Property is not active for bookings: " + property.getId());
        }
        RoomType roomType = property.getRoomType(command.roomTypeId());

        if (!roomType.canAccommodate(command.guestCount(), command.roomCount())) {
            throw new ValidationException(
                    "Room type '%s' accommodates at most %d guests per room (%d rooms cannot fit %d guests)"
                            .formatted(roomType.name(), roomType.maxGuests(), command.roomCount(), command.guestCount())
            );
        }

        return lockManager.executeWithLock(property.getId(), roomType.id(), () -> {
            int availableRooms = availabilityService.getAvailableRooms(property, roomType, command.dateRange());
            if (availableRooms < command.roomCount()) {
                throw new InsufficientInventoryException(
                        "Requested %d room(s) of type '%s', but only %d available for %s to %s"
                                .formatted(command.roomCount(), roomType.name(), availableRooms,
                                        command.dateRange().checkIn(), command.dateRange().checkOut())
                );
            }

            double occupancyRatio = availabilityService.getOccupancyRatio(property, roomType, command.dateRange());
            PriceBreakdown priceBreakdown = pricingStrategy.calculatePrice(
                    property,
                    roomType,
                    command.dateRange(),
                    command.roomCount(),
                    occupancyRatio
            );

            Booking booking = new Booking(
                    "bkg-" + UUID.randomUUID(),
                    property.getId(),
                    roomType.id(),
                    command.guestName(),
                    command.guestEmail(),
                    command.dateRange(),
                    command.guestCount(),
                    command.roomCount(),
                    priceBreakdown,
                    clock.instant()
            );

            return bookingRepository.save(booking);
        });
    }

    public Booking getBooking(String bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking", bookingId));
    }

    public List<Booking> listBookingsForProperty(String propertyId) {
        propertyRepository.findById(propertyId)
                .orElseThrow(() -> new ResourceNotFoundException("Property", propertyId));
        return bookingRepository.findByPropertyId(propertyId);
    }

    public record CreateBookingCommand(
            String propertyId,
            String roomTypeId,
            String guestName,
            String guestEmail,
            DateRange dateRange,
            int guestCount,
            int roomCount
    ) {
    }
}
