package com.rupeek.hotelbooking.application;

import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.PriceBreakdown;
import com.rupeek.hotelbooking.domain.model.Property;
import com.rupeek.hotelbooking.domain.model.RoomType;
import com.rupeek.hotelbooking.domain.port.AvailableRoomOption;
import com.rupeek.hotelbooking.domain.port.PricingStrategy;
import com.rupeek.hotelbooking.domain.port.PropertyFilter;
import com.rupeek.hotelbooking.domain.port.PropertyRepository;
import com.rupeek.hotelbooking.domain.port.PropertySearchCriteria;
import com.rupeek.hotelbooking.domain.port.PropertySearchResult;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Discovers properties matching guest capacity, date availability, and pluggable search filters.
 */
public class PropertyDiscoveryService {

    private final PropertyRepository propertyRepository;
    private final InventoryAvailabilityService availabilityService;
    private final PricingStrategy pricingStrategy;
    private final List<PropertyFilter> filters;
    private final Clock clock;

    public PropertyDiscoveryService(
            PropertyRepository propertyRepository,
            InventoryAvailabilityService availabilityService,
            PricingStrategy pricingStrategy,
            List<PropertyFilter> filters,
            Clock clock
    ) {
        this.propertyRepository = propertyRepository;
        this.availabilityService = availabilityService;
        this.pricingStrategy = pricingStrategy;
        this.filters = filters == null ? List.of() : List.copyOf(filters);
        this.clock = clock;
    }

    public List<PropertySearchResult> search(PropertySearchCriteria criteria) {
        LocalDate today = LocalDate.now(clock);
        if (criteria.dateRange().checkIn().isBefore(today)) {
            throw new ValidationException("Search check-in date cannot be in the past");
        }

        return propertyRepository.findAllActive().stream()
                .map(property -> buildCandidate(property, criteria))
                .flatMap(Optional::stream)
                .map(candidate -> applyFilters(candidate, criteria))
                .flatMap(Optional::stream)
                .sorted(Comparator
                        .comparing((PropertySearchResult r) -> minEffectivePrice(r))
                        .thenComparing(Comparator.comparingInt((PropertySearchResult r) -> r.property().getStarRating()).reversed())
                        .thenComparing(r -> r.property().getName()))
                .toList();
    }

    private Optional<PropertySearchResult> buildCandidate(Property property, PropertySearchCriteria criteria) {
        List<AvailableRoomOption> options = property.getRoomTypes().stream()
                .filter(rt -> rt.canAccommodate(criteria.guestCount(), criteria.roomCount()))
                .map(rt -> evaluateRoomOption(property, rt, criteria))
                .flatMap(Optional::stream)
                .sorted(Comparator.comparing(AvailableRoomOption::effectivePricePerNight))
                .toList();

        if (options.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new PropertySearchResult(property, options));
    }

    private Optional<AvailableRoomOption> evaluateRoomOption(
            Property property,
            RoomType roomType,
            PropertySearchCriteria criteria
    ) {
        int available = availabilityService.getAvailableRooms(property, roomType, criteria.dateRange());
        if (available < criteria.roomCount()) {
            return Optional.empty();
        }
        double occupancyRatio = availabilityService.getOccupancyRatio(property, roomType, criteria.dateRange());
        PriceBreakdown breakdown = pricingStrategy.calculatePrice(
                property,
                roomType,
                criteria.dateRange(),
                criteria.roomCount(),
                occupancyRatio
        );
        BigDecimal divisor = BigDecimal.valueOf((long) criteria.dateRange().nights() * criteria.roomCount());
        Money effectivePerNight = new Money(
                breakdown.totalAmount().amount().divide(divisor, 2, RoundingMode.HALF_UP),
                breakdown.totalAmount().currency()
        );
        return Optional.of(new AvailableRoomOption(roomType, available, breakdown, effectivePerNight));
    }

    private Optional<PropertySearchResult> applyFilters(
            PropertySearchResult candidate,
            PropertySearchCriteria criteria
    ) {
        Optional<PropertySearchResult> current = Optional.of(candidate);
        for (PropertyFilter filter : filters) {
            if (current.isEmpty()) {
                return Optional.empty();
            }
            current = filter.apply(current.get(), criteria);
        }
        return current;
    }

    private Money minEffectivePrice(PropertySearchResult result) {
        return result.availableRoomOptions().stream()
                .map(AvailableRoomOption::effectivePricePerNight)
                .min(Money::compareTo)
                .orElseThrow();
    }
}
