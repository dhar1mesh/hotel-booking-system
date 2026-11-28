package com.rupeek.hotelbooking.api.controller;

import com.rupeek.hotelbooking.api.dto.PropertyDtos.OnboardPropertyRequest;
import com.rupeek.hotelbooking.api.dto.PropertyDtos.OnboardStandalonePropertyRequest;
import com.rupeek.hotelbooking.api.dto.PropertyDtos.PropertyResponse;
import com.rupeek.hotelbooking.api.dto.PropertyDtos.PropertySearchRequest;
import com.rupeek.hotelbooking.api.dto.PropertyDtos.PropertySearchResultResponse;
import com.rupeek.hotelbooking.api.dto.PropertyDtos.RoomTypeRequest;
import com.rupeek.hotelbooking.application.OwnerAndPropertyService;
import com.rupeek.hotelbooking.application.OwnerAndPropertyService.OnboardPropertyCommand;
import com.rupeek.hotelbooking.application.OwnerAndPropertyService.OnboardStandalonePropertyCommand;
import com.rupeek.hotelbooking.application.PropertyDiscoveryService;
import com.rupeek.hotelbooking.domain.model.Amenity;
import com.rupeek.hotelbooking.domain.model.DateRange;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.port.PropertySearchCriteria;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/properties")
@Tag(name = "Properties", description = "Onboard properties and discover available stays")
public class PropertyController {

    private final OwnerAndPropertyService ownerAndPropertyService;
    private final PropertyDiscoveryService discoveryService;

    public PropertyController(
            OwnerAndPropertyService ownerAndPropertyService,
            PropertyDiscoveryService discoveryService
    ) {
        this.ownerAndPropertyService = ownerAndPropertyService;
        this.discoveryService = discoveryService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Onboard a property under an existing owner account")
    public PropertyResponse onboardProperty(@Valid @RequestBody OnboardPropertyRequest request) {
        Property property = ownerAndPropertyService.onboardProperty(new OnboardPropertyCommand(
                request.ownerId(),
                request.name(),
                request.location().toDomain(),
                request.starRating(),
                request.amenities(),
                request.roomTypes().stream().map(RoomTypeRequest::toSpec).toList()
        ));
        return PropertyResponse.from(property);
    }

    @PostMapping("/standalone")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Onboard a standalone property (creates an INDIVIDUAL owner and uses unified onboarding)")
    public PropertyResponse onboardStandaloneProperty(
            @Valid @RequestBody OnboardStandalonePropertyRequest request
    ) {
        Property property = ownerAndPropertyService.onboardStandaloneProperty(new OnboardStandalonePropertyCommand(
                request.ownerName(),
                request.ownerEmail(),
                request.propertyName(),
                request.location().toDomain(),
                request.starRating(),
                request.amenities(),
                request.roomTypes().stream().map(RoomTypeRequest::toSpec).toList()
        ));
        return PropertyResponse.from(property);
    }

    @GetMapping("/{propertyId}")
    @Operation(summary = "Fetch a property by ID")
    public PropertyResponse getProperty(@PathVariable String propertyId) {
        return PropertyResponse.from(ownerAndPropertyService.getProperty(propertyId));
    }

    @PostMapping("/search")
    @Operation(summary = "Discover available properties using search criteria and extensible filters")
    public List<PropertySearchResultResponse> searchProperties(@Valid @RequestBody PropertySearchRequest request) {
        return discoveryService.search(request.toCriteria()).stream()
                .map(PropertySearchResultResponse::from)
                .toList();
    }

    @GetMapping("/search")
    @Operation(summary = "Discover available properties via query parameters")
    public List<PropertySearchResultResponse> searchPropertiesByQuery(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String locality,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut,
            @RequestParam int guestCount,
            @RequestParam(defaultValue = "1") int roomCount,
            @RequestParam(required = false) BigDecimal minPricePerNight,
            @RequestParam(required = false) BigDecimal maxPricePerNight,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) Integer minStarRating,
            @RequestParam(required = false) Set<Amenity> amenities
    ) {
        PropertySearchCriteria criteria = new PropertySearchCriteria(
                city,
                locality,
                new DateRange(checkIn, checkOut),
                guestCount,
                roomCount,
                minPricePerNight == null ? null : Money.of(minPricePerNight, currency),
                maxPricePerNight == null ? null : Money.of(maxPricePerNight, currency),
                minStarRating,
                amenities
        );
        return discoveryService.search(criteria).stream()
                .map(PropertySearchResultResponse::from)
                .toList();
    }
}
