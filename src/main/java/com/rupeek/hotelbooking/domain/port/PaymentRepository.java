package com.rupeek.hotelbooking.domain.port;

import com.rupeek.hotelbooking.domain.model.Payment;

import java.util.List;
import java.util.Optional;

public interface PaymentRepository {

    Payment save(Payment payment);

    Optional<Payment> findById(String paymentId);

    List<Payment> findByBookingId(String bookingId);

    Optional<Payment> findByBookingIdAndIdempotencyKey(String bookingId, String idempotencyKey);
}
