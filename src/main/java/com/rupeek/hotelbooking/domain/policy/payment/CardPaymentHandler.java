package com.rupeek.hotelbooking.domain.policy.payment;

import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.PaymentMethodType;
import com.rupeek.hotelbooking.domain.port.PaymentDetails;
import com.rupeek.hotelbooking.domain.port.PaymentGateway;
import com.rupeek.hotelbooking.domain.port.PaymentMethodHandler;

import java.util.Map;

public class CardPaymentHandler implements PaymentMethodHandler {

    @Override
    public PaymentMethodType supportedType() {
        return PaymentMethodType.CARD;
    }

    @Override
    public void validate(PaymentDetails details) {
        if (!(details instanceof CardPaymentDetails card)) {
            throw new ValidationException("Expected CARD payment details");
        }
        if (card.cardLast4() == null || !card.cardLast4().matches("\\d{4}")) {
            throw new ValidationException("Card last4 must be exactly 4 digits");
        }
        if (card.cardNetwork() == null || card.cardNetwork().isBlank()) {
            throw new ValidationException("Card network is required");
        }
        if (card.cardToken() == null || card.cardToken().isBlank()) {
            throw new ValidationException("Card token is required");
        }
    }

    @Override
    public PaymentGateway.GatewayChargeRequest toGatewayRequest(
            Booking booking,
            PaymentDetails details,
            String idempotencyKey
    ) {
        CardPaymentDetails card = (CardPaymentDetails) details;
        return new PaymentGateway.GatewayChargeRequest(
                booking.getId(),
                idempotencyKey,
                PaymentMethodType.CARD,
                booking.getTotalAmount(),
                Map.of(
                        "cardLast4", card.cardLast4(),
                        "cardNetwork", card.cardNetwork().trim().toUpperCase(),
                        "cardToken", card.cardToken().trim()
                )
        );
    }
}
