package com.rupeek.hotelbooking.config;

import com.rupeek.hotelbooking.application.BookingService;
import com.rupeek.hotelbooking.application.CancellationService;
import com.rupeek.hotelbooking.application.InventoryAvailabilityService;
import com.rupeek.hotelbooking.application.OwnerAndPropertyService;
import com.rupeek.hotelbooking.application.PaymentService;
import com.rupeek.hotelbooking.application.PropertyDiscoveryService;
import com.rupeek.hotelbooking.domain.policy.cancellation.TieredTimeBasedCancellationPolicy;
import com.rupeek.hotelbooking.domain.policy.filter.AmenitiesPropertyFilter;
import com.rupeek.hotelbooking.domain.policy.filter.LocationPropertyFilter;
import com.rupeek.hotelbooking.domain.policy.filter.MinStarRatingPropertyFilter;
import com.rupeek.hotelbooking.domain.policy.filter.PriceRangePropertyFilter;
import com.rupeek.hotelbooking.domain.policy.payment.CardPaymentHandler;
import com.rupeek.hotelbooking.domain.policy.payment.UpiPaymentHandler;
import com.rupeek.hotelbooking.domain.policy.payment.WalletPaymentHandler;
import com.rupeek.hotelbooking.domain.policy.pricing.DynamicPricingStrategy;
import com.rupeek.hotelbooking.domain.port.BookingRepository;
import com.rupeek.hotelbooking.domain.port.CancellationPolicy;
import com.rupeek.hotelbooking.domain.port.InventoryLockManager;
import com.rupeek.hotelbooking.domain.port.OwnerAccountRepository;
import com.rupeek.hotelbooking.domain.port.PaymentGateway;
import com.rupeek.hotelbooking.domain.port.PaymentMethodHandler;
import com.rupeek.hotelbooking.domain.port.PaymentRepository;
import com.rupeek.hotelbooking.domain.port.PricingStrategy;
import com.rupeek.hotelbooking.domain.port.PropertyFilter;
import com.rupeek.hotelbooking.domain.port.PropertyRepository;
import com.rupeek.hotelbooking.infrastructure.concurrency.StripedInventoryLockManager;
import com.rupeek.hotelbooking.infrastructure.gateway.MockPaymentGateway;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryBookingRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryOwnerAccountRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryPaymentRepository;
import com.rupeek.hotelbooking.infrastructure.persistence.InMemoryPropertyRepository;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.util.List;

/**
 * Wires pure-Java domain policies, infrastructure adapters, and application services.
 */
@Configuration
public class HotelBookingConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public OwnerAccountRepository ownerAccountRepository() {
        return new InMemoryOwnerAccountRepository();
    }

    @Bean
    public PropertyRepository propertyRepository() {
        return new InMemoryPropertyRepository();
    }

    @Bean
    public BookingRepository bookingRepository() {
        return new InMemoryBookingRepository();
    }

    @Bean
    public PaymentRepository paymentRepository() {
        return new InMemoryPaymentRepository();
    }

    @Bean
    public InventoryLockManager inventoryLockManager() {
        return new StripedInventoryLockManager();
    }

    @Bean
    public PaymentGateway paymentGateway() {
        return new MockPaymentGateway();
    }

    @Bean
    public PricingStrategy pricingStrategy() {
        return new DynamicPricingStrategy();
    }

    @Bean
    public CancellationPolicy cancellationPolicy() {
        return new TieredTimeBasedCancellationPolicy();
    }

    @Bean
    public List<PropertyFilter> propertyFilters() {
        return List.of(
                new LocationPropertyFilter(),
                new MinStarRatingPropertyFilter(),
                new PriceRangePropertyFilter(),
                new AmenitiesPropertyFilter()
        );
    }

    @Bean
    public List<PaymentMethodHandler> paymentMethodHandlers() {
        return List.of(
                new CardPaymentHandler(),
                new UpiPaymentHandler(),
                new WalletPaymentHandler()
        );
    }

    @Bean
    public OwnerAndPropertyService ownerAndPropertyService(
            OwnerAccountRepository ownerRepository,
            PropertyRepository propertyRepository,
            Clock clock
    ) {
        return new OwnerAndPropertyService(ownerRepository, propertyRepository, clock);
    }

    @Bean
    public InventoryAvailabilityService inventoryAvailabilityService(BookingRepository bookingRepository) {
        return new InventoryAvailabilityService(bookingRepository);
    }

    @Bean
    public PropertyDiscoveryService propertyDiscoveryService(
            PropertyRepository propertyRepository,
            InventoryAvailabilityService availabilityService,
            PricingStrategy pricingStrategy,
            List<PropertyFilter> filters,
            Clock clock
    ) {
        return new PropertyDiscoveryService(
                propertyRepository,
                availabilityService,
                pricingStrategy,
                filters,
                clock
        );
    }

    @Bean
    public BookingService bookingService(
            PropertyRepository propertyRepository,
            BookingRepository bookingRepository,
            InventoryAvailabilityService availabilityService,
            InventoryLockManager lockManager,
            PricingStrategy pricingStrategy,
            Clock clock
    ) {
        return new BookingService(
                propertyRepository,
                bookingRepository,
                availabilityService,
                lockManager,
                pricingStrategy,
                clock
        );
    }

    @Bean
    public PaymentService paymentService(
            BookingRepository bookingRepository,
            PaymentRepository paymentRepository,
            PaymentGateway paymentGateway,
            InventoryLockManager lockManager,
            List<PaymentMethodHandler> handlers,
            Clock clock
    ) {
        return new PaymentService(
                bookingRepository,
                paymentRepository,
                paymentGateway,
                lockManager,
                handlers,
                clock
        );
    }

    @Bean
    public CancellationService cancellationService(
            BookingRepository bookingRepository,
            PaymentRepository paymentRepository,
            PaymentGateway paymentGateway,
            CancellationPolicy cancellationPolicy,
            InventoryLockManager lockManager,
            Clock clock
    ) {
        return new CancellationService(
                bookingRepository,
                paymentRepository,
                paymentGateway,
                cancellationPolicy,
                lockManager,
                clock
        );
    }

    @Bean
    public OpenAPI hotelBookingOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Hotel Booking Platform API")
                        .version("v1")
                        .description("Backend API for property onboarding, discovery, booking, payment, and cancellation."));
    }
}
