package com.rupeek.hotelbooking.application;

import com.rupeek.hotelbooking.domain.exception.ResourceNotFoundException;
import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.model.Location;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.OwnerAccount;
import com.rupeek.hotelbooking.domain.model.OwnerType;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.model.RoomType;
import com.rupeek.hotelbooking.domain.port.OwnerAccountRepository;
import com.rupeek.hotelbooking.domain.port.PropertyRepository;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Manages onboarding for both single-property owners and multi-property groups
 * using a unified owner-to-properties model.
 */
public class OwnerAndPropertyService {

    private final OwnerAccountRepository ownerRepository;
    private final PropertyRepository propertyRepository;
    private final Clock clock;

    public OwnerAndPropertyService(
            OwnerAccountRepository ownerRepository,
            PropertyRepository propertyRepository,
            Clock clock
    ) {
        this.ownerRepository = ownerRepository;
        this.propertyRepository = propertyRepository;
        this.clock = clock;
    }

    public OwnerAccount registerOwner(RegisterOwnerCommand command) {
        OwnerAccount owner = new OwnerAccount(
                "own-" + UUID.randomUUID(),
                command.name(),
                command.email(),
                command.type(),
                clock.instant()
        );
        return ownerRepository.save(owner);
    }

    public OwnerAccount getOwner(String ownerId) {
        return ownerRepository.findById(ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("OwnerAccount", ownerId));
    }

    public List<Property> getPropertiesForOwner(String ownerId) {
        getOwner(ownerId);
        return propertyRepository.findByOwnerId(ownerId);
    }

    public Property onboardProperty(OnboardPropertyCommand command) {
        OwnerAccount owner = getOwner(command.ownerId());
        if (command.roomTypes() == null || command.roomTypes().isEmpty()) {
            throw new ValidationException("At least one room type is required to onboard a property");
        }
        List<RoomType> roomTypes = command.roomTypes().stream()
                .map(rt -> new RoomType(
                        "rt-" + UUID.randomUUID(),
                        rt.name(),
                        rt.description(),
                        rt.maxGuests(),
                        rt.totalRooms(),
                        rt.basePricePerNight(),
                        rt.amenities()
                ))
                .toList();

        Property property = new Property(
                "prop-" + UUID.randomUUID(),
                owner.getId(),
                command.name(),
                command.location(),
                command.starRating(),
                command.amenities(),
                roomTypes,
                clock.instant()
        );

        Property saved = propertyRepository.save(property);
        owner.registerProperty(saved.getId());
        ownerRepository.save(owner);
        return saved;
    }

    /**
     * Convenience entry point for onboarding a single standalone property.
     * Creates an INDIVIDUAL owner account and delegates to the same {@link #onboardProperty} flow.
     */
    public Property onboardStandaloneProperty(OnboardStandalonePropertyCommand command) {
        OwnerAccount owner = registerOwner(new RegisterOwnerCommand(
                command.ownerName(),
                command.ownerEmail(),
                OwnerType.INDIVIDUAL
        ));
        return onboardProperty(new OnboardPropertyCommand(
                owner.getId(),
                command.propertyName(),
                command.location(),
                command.starRating(),
                command.amenities(),
                command.roomTypes()
        ));
    }

    public Property getProperty(String propertyId) {
        return propertyRepository.findById(propertyId)
                .orElseThrow(() -> new ResourceNotFoundException("Property", propertyId));
    }

    public record RegisterOwnerCommand(String name, String email, OwnerType type) {
    }

    public record RoomTypeSpec(
            String name,
            String description,
            int maxGuests,
            int totalRooms,
            Money basePricePerNight,
            Set<Amenity> amenities
    ) {
    }

    public record OnboardPropertyCommand(
            String ownerId,
            String name,
            Location location,
            int starRating,
            Set<Amenity> amenities,
            List<RoomTypeSpec> roomTypes
    ) {
    }

    public record OnboardStandalonePropertyCommand(
            String ownerName,
            String ownerEmail,
            String propertyName,
            Location location,
            int starRating,
            Set<Amenity> amenities,
            List<RoomTypeSpec> roomTypes
    ) {
    }
}
