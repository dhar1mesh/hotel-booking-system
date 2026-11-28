package com.rupeek.hotelbooking.application;

import com.rupeek.hotelbooking.domain.exception.InvalidBookingStateException;
import com.rupeek.hotelbooking.domain.exception.ResourceNotFoundException;
import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.BookingStatus;
import com.rupeek.hotelbooking.domain.model.Payment;
import com.rupeek.hotelbooking.domain.model.PaymentMethodType;
import com.rupeek.hotelbooking.domain.model.PaymentStatus;
import com.rupeek.hotelbooking.domain.port.BookingRepository;
import com.rupeek.hotelbooking.domain.port.InventoryLockManager;
import com.rupeek.hotelbooking.domain.port.PaymentDetails;
import com.rupeek.hotelbooking.domain.port.PaymentGateway;
import com.rupeek.hotelbooking.domain.port.PaymentMethodHandler;
import com.rupeek.hotelbooking.domain.port.PaymentRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Processes booking payments with idempotency support and drives booking state transitions
 * based on payment gateway outcomes.
 */
public class PaymentService {

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentGateway paymentGateway;
    private final InventoryLockManager lockManager;
    private final Map<PaymentMethodType, PaymentMethodHandler> handlersByType;
    private final Clock clock;

    public PaymentService(
            BookingRepository bookingRepository,
            PaymentRepository paymentRepository,
            PaymentGateway paymentGateway,
            InventoryLockManager lockManager,
            List<PaymentMethodHandler> handlers,
            Clock clock
    ) {
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.paymentGateway = paymentGateway;
        this.lockManager = lockManager;
        this.handlersByType = new EnumMap<>(PaymentMethodType.class);
        for (PaymentMethodHandler handler : handlers) {
            this.handlersByType.put(handler.supportedType(), handler);
        }
        this.clock = clock;
    }

    public PaymentOutcome processPayment(ProcessPaymentCommand command) {
        if (command.idempotencyKey() == null || command.idempotencyKey().isBlank()) {
            throw new ValidationException("Idempotency key is required for payment processing");
        }
        if (command.details() == null) {
            throw new ValidationException("Payment details are required");
        }

        Booking booking = bookingRepository.findById(command.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking", command.bookingId()));

        String normalizedKey = command.idempotencyKey().trim();

        Optional<Payment> fastHit = paymentRepository.findByBookingIdAndIdempotencyKey(booking.getId(), normalizedKey);
        if (fastHit.isPresent()) {
            return new PaymentOutcome(fastHit.get(), booking, true);
        }

        return lockManager.executeWithLock(booking.getPropertyId(), booking.getRoomTypeId(), () -> {
            Optional<Payment> lockedHit = paymentRepository.findByBookingIdAndIdempotencyKey(
                    booking.getId(),
                    normalizedKey
            );
            if (lockedHit.isPresent()) {
                return new PaymentOutcome(lockedHit.get(), booking, true);
            }

            if (booking.getStatus() != BookingStatus.PENDING_PAYMENT) {
                throw new InvalidBookingStateException(
                        "Cannot accept payment for booking %s in state %s".formatted(booking.getId(), booking.getStatus())
                );
            }

            PaymentMethodHandler handler = handlersByType.get(command.details().methodType());
            if (handler == null) {
                throw new ValidationException("Unsupported payment method: " + command.details().methodType());
            }
            handler.validate(command.details());

            PaymentGateway.GatewayChargeRequest gatewayRequest =
                    handler.toGatewayRequest(booking, command.details(), normalizedKey);
            PaymentGateway.GatewayChargeResponse response = paymentGateway.charge(gatewayRequest);

            Instant now = clock.instant();
            Payment payment = new Payment(
                    "pay-" + UUID.randomUUID(),
                    booking.getId(),
                    normalizedKey,
                    command.details().methodType(),
                    booking.getTotalAmount(),
                    response.success() ? PaymentStatus.SUCCEEDED : PaymentStatus.FAILED,
                    response.transactionId(),
                    response.failureReason(),
                    now
            );
            paymentRepository.save(payment);

            if (response.success()) {
                booking.confirmPayment(payment.id(), now);
            } else {
                booking.failPayment(payment.id(), now);
            }
            bookingRepository.save(booking);

            return new PaymentOutcome(payment, booking, false);
        });
    }

    public record ProcessPaymentCommand(
            String bookingId,
            String idempotencyKey,
            PaymentDetails details
    ) {
    }

    public record PaymentOutcome(
            Payment payment,
            Booking booking,
            boolean idempotentReplay
    ) {
    }
}
