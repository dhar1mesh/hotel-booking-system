package com.rupeek.hotelbooking.domain.policy.payment;

import com.rupeek.hotelbooking.domain.model.PaymentMethodType;
import com.rupeek.hotelbooking.domain.port.PaymentDetails;

public record CardPaymentDetails(
        String cardLast4,
        String cardNetwork,
        String cardToken
) implements PaymentDetails {

    @Override
    public PaymentMethodType methodType() {
        return PaymentMethodType.CARD;
    }
}
