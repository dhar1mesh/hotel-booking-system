package com.rupeek.hotelbooking.infrastructure.persistence;

import com.rupeek.hotelbooking.domain.model.Payment;
import com.rupeek.hotelbooking.domain.port.PaymentRepository;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryPaymentRepository implements PaymentRepository {

    private final ConcurrentHashMap<String, Payment> byId = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Payment> byBookingAndIdempotencyKey = new ConcurrentHashMap<>();

    @Override
    public Payment save(Payment payment) {
        byId.put(payment.id(), payment);
        byBookingAndIdempotencyKey.put(compositeKey(payment.bookingId(), payment.idempotencyKey()), payment);
        return payment;
    }

    @Override
    public Optional<Payment> findById(String paymentId) {
        return Optional.ofNullable(byId.get(paymentId));
    }

    @Override
    public List<Payment> findByBookingId(String bookingId) {
        return byId.values().stream()
                .filter(p -> p.bookingId().equals(bookingId))
                .toList();
    }

    @Override
    public Optional<Payment> findByBookingIdAndIdempotencyKey(String bookingId, String idempotencyKey) {
        if (bookingId == null || idempotencyKey == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byBookingAndIdempotencyKey.get(compositeKey(bookingId, idempotencyKey)));
    }

    private String compositeKey(String bookingId, String idempotencyKey) {
        return bookingId + "::" + idempotencyKey;
    }
}
