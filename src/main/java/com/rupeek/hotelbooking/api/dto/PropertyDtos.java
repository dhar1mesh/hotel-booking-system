package com.rupeek.hotelbooking.api.dto;

import com.rupeek.hotelbooking.application.OwnerAndPropertyService;
import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Location;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.PriceBreakdown;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.model.RoomType;
import com.rupeek.hotelbooking.domain.port.AvailableRoomOption;
import com.rupeek.hotelbooking.domain.port.PropertySearchCriteria;
import com.rupeek.hotelbooking.domain.port.PropertySearchResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

public final class PropertyDtos {

    private PropertyDtos() {
    }

    public record LocationDto(
            @NotBlank String city,
            @NotBlank String locality,
            @NotBlank String address,
            String country
    ) {
        public Location toDomain() {
            return new Location(city, locality, address, country);
        }

        public static LocationDto from(Location loc) {
            return new LocationDto(loc.city(), loc.locality(), loc.address(), loc.country());
        }
    }

    public record RoomTypeRequest(
            @NotBlank String name,
            String description,
            @Min(1) int maxGuests,
            @Min(1) int totalRooms,
            @NotNull @DecimalMin("0.01") BigDecimal basePricePerNight,
            String currency,
            Set<Amenity> amenities
    ) {
        public OwnerAndPropertyService.RoomTypeSpec toSpec() {
            return new OwnerAndPropertyService.RoomTypeSpec(
                    name,
                    description,
                    maxGuests,
                    totalRooms,
                    Money.of(basePricePerNight, currency),
                    amenities
            );
        }
    }

    public record OnboardPropertyRequest(
            @NotBlank String ownerId,
            @NotBlank String name,
            @NotNull @Valid LocationDto location,
            @Min(1) @Max(5) int starRating,
            Set<Amenity> amenities,
            @NotEmpty @Valid List<RoomTypeRequest> roomTypes
    ) {
    }

    public record OnboardStandalonePropertyRequest(
            @NotBlank String ownerName,
            @NotBlank @Email String ownerEmail,
            @NotBlank String propertyName,
            @NotNull @Valid LocationDto location,
            @Min(1) @Max(5) int starRating,
            Set<Amenity> amenities,
            @NotEmpty @Valid List<RoomTypeRequest> roomTypes
    ) {
    }

    public record RoomTypeResponse(
            String id,
            String name,
            String description,
            int maxGuests,
            int totalRooms,
            BigDecimal basePricePerNight,
            String currency,
            Set<Amenity> amenities
    ) {
        public static RoomTypeResponse from(RoomType rt) {
            return new RoomTypeResponse(
                    rt.id(),
                    rt.name(),
                    rt.description(),
                    rt.maxGuests(),
                    rt.totalRooms(),
                    rt.basePricePerNight().amount(),
                    rt.basePricePerNight().currency().getCurrencyCode(),
                    rt.amenities()
            );
        }
    }

    public record PropertyResponse(
            String id,
            String ownerId,
            String name,
            LocationDto location,
            int starRating,
            Set<Amenity> amenities,
            List<RoomTypeResponse> roomTypes,
            boolean active,
            Instant createdAt
    ) {
        public static PropertyResponse from(Property property) {
            return new PropertyResponse(
                    property.getId(),
                    property.getOwnerId(),
                    property.getName(),
                    LocationDto.from(property.getLocation()),
                    property.getStarRating(),
                    property.getAmenities(),
                    property.getRoomTypes().stream().map(RoomTypeResponse::from).toList(),
                    property.isActive(),
                    property.getCreatedAt()
            );
        }
    }

    public record PropertySearchRequest(
            String city,
            String locality,
            @NotNull LocalDate checkIn,
            @NotNull LocalDate checkOut,
            @Min(1) int guestCount,
            Integer roomCount,
            BigDecimal minPricePerNight,
            BigDecimal maxPricePerNight,
            String currency,
            @Min(1) @Max(5) Integer minStarRating,
            Set<Amenity> requiredAmenities
    ) {
        public PropertySearchCriteria toCriteria() {
            int rooms = roomCount == null ? 1 : roomCount;
            Money minPrice = minPricePerNight == null ? null : Money.of(minPricePerNight, currency);
            Money maxPrice = maxPricePerNight == null ? null : Money.of(maxPricePerNight, currency);
            return new PropertySearchCriteria(
                    city,
                    locality,
                    new DateRange(checkIn, checkOut),
                    guestCount,
                    rooms,
                    minPrice,
                    maxPrice,
                    minStarRating,
                    requiredAmenities
            );
        }
    }

    public record AvailableRoomOptionResponse(
            RoomTypeResponse roomType,
            int availableRooms,
            BigDecimal effectivePricePerNight,
            BigDecimal totalPrice,
            String currency,
            String pricingStrategy,
            List<PriceBreakdown.NightlyRate> nightlyRates
    ) {
        public static AvailableRoomOptionResponse from(AvailableRoomOption option) {
            return new AvailableRoomOptionResponse(
                    RoomTypeResponse.from(option.roomType()),
                    option.availableRooms(),
                    option.effectivePricePerNight().amount(),
                    option.priceBreakdown().totalAmount().amount(),
                    option.priceBreakdown().totalAmount().currency().getCurrencyCode(),
                    option.priceBreakdown().pricingStrategyName(),
                    option.priceBreakdown().nightlyRates()
            );
        }
    }

    public record PropertySearchResultResponse(
            PropertyResponse property,
            List<AvailableRoomOptionResponse> availableRoomOptions
    ) {
        public static PropertySearchResultResponse from(PropertySearchResult result) {
            return new PropertySearchResultResponse(
                    PropertyResponse.from(result.property()),
                    result.availableRoomOptions().stream()
                            .map(AvailableRoomOptionResponse::from)
                            .toList()
            );
        }
    }
}
