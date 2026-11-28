package com.rupeek.hotelbooking.domain.policy.payment;

import com.rupeek.hotelbooking.domain.model.PaymentMethodType;
import com.rupeek.hotelbooking.domain.port.PaymentDetails;

public record UpiPaymentDetails(String vpa) implements PaymentDetails {

    @Override
    public PaymentMethodType methodType() {
        return PaymentMethodType.UPI;
    }
}
