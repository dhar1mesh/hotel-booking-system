package com.rupeek.hotelbooking.application;

import com.rupeek.hotelbooking.domain.exception.InvalidBookingStateException;
import com.rupeek.hotelbooking.domain.exception.PaymentProcessingException;
import com.rupeek.hotelbooking.domain.exception.ResourceNotFoundException;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.BookingStatus;
import com.rupeek.hotelbooking.domain.model.CancellationDetails;
import com.rupeek.hotelbooking.domain.model.Money;
import com.rupeek.hotelbooking.domain.model.Payment;
import com.rupeek.hotelbooking.domain.port.BookingRepository;
import com.rupeek.hotelbooking.domain.port.CancellationPolicy;
import com.rupeek.hotelbooking.domain.port.InventoryLockManager;
import com.rupeek.hotelbooking.domain.port.PaymentGateway;
import com.rupeek.hotelbooking.domain.port.PaymentRepository;

import java.time.Clock;
import java.time.Instant;

/**
 * Cancels bookings, applies a pluggable {@link CancellationPolicy}, triggers gateway refunds
 * when applicable, and releases held room inventory.
 */
public class CancellationService {

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentGateway paymentGateway;
    private final CancellationPolicy cancellationPolicy;
    private final InventoryLockManager lockManager;
    private final Clock clock;

    public CancellationService(
            BookingRepository bookingRepository,
            PaymentRepository paymentRepository,
            PaymentGateway paymentGateway,
            CancellationPolicy cancellationPolicy,
            InventoryLockManager lockManager,
            Clock clock
    ) {
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.paymentGateway = paymentGateway;
        this.cancellationPolicy = cancellationPolicy;
        this.lockManager = lockManager;
        this.clock = clock;
    }

    public Booking cancelBooking(CancelBookingCommand command) {
        Booking booking = bookingRepository.findById(command.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking", command.bookingId()));

        return lockManager.executeWithLock(booking.getPropertyId(), booking.getRoomTypeId(), () -> {
            if (!booking.getStatus().isCancellable()) {
                throw new InvalidBookingStateException(
                        "Cannot cancel booking %s in state %s".formatted(booking.getId(), booking.getStatus())
                );
            }

            Instant now = clock.instant();
            Money refundAmount = cancellationPolicy.calculateRefund(booking, now);

            if (booking.getStatus() == BookingStatus.CONFIRMED && refundAmount.isPositive()) {
                Payment payment = paymentRepository.findById(booking.getPaymentId())
                        .orElseThrow(() -> new ResourceNotFoundException("Payment", booking.getPaymentId()));
                PaymentGateway.GatewayRefundResponse refundResponse = paymentGateway.refund(
                        new PaymentGateway.GatewayRefundRequest(
                                payment.id(),
                                payment.gatewayTransactionId(),
                                refundAmount,
                                command.reason()
                        )
                );
                if (!refundResponse.success()) {
                    throw new PaymentProcessingException(
                            "Refund failed at payment gateway: " + refundResponse.failureReason()
                    );
                }
            }

            CancellationDetails details = new CancellationDetails(
                    command.reason(),
                    now,
                    refundAmount,
                    cancellationPolicy.name()
            );
            booking.cancel(details);
            return bookingRepository.save(booking);
        });
    }

    public record CancelBookingCommand(String bookingId, String reason) {
    }
}
