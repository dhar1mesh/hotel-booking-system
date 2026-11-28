package com.rupeek.hotelbooking.domain.policy.payment;

import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.PaymentMethodType;
import com.rupeek.hotelbooking.domain.port.PaymentDetails;
import com.rupeek.hotelbooking.domain.port.PaymentGateway;
import com.rupeek.hotelbooking.domain.port.PaymentMethodHandler;

import java.util.Map;
import java.util.regex.Pattern;

public class UpiPaymentHandler implements PaymentMethodHandler {

    private static final Pattern VPA_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{2,}@[a-zA-Z0-9.-]{2,}$");

    @Override
    public PaymentMethodType supportedType() {
        return PaymentMethodType.UPI;
    }

    @Override
    public void validate(PaymentDetails details) {
        if (!(details instanceof UpiPaymentDetails upi)) {
            throw new ValidationException("Expected UPI payment details");
        }
        if (upi.vpa() == null || !VPA_PATTERN.matcher(upi.vpa().trim()).matches()) {
            throw new ValidationException("Valid UPI VPA (e.g. user@bank) is required");
        }
    }

    @Override
    public PaymentGateway.GatewayChargeRequest toGatewayRequest(
            Booking booking,
            PaymentDetails details,
            String idempotencyKey
    ) {
        UpiPaymentDetails upi = (UpiPaymentDetails) details;
        return new PaymentGateway.GatewayChargeRequest(
                booking.getId(),
                idempotencyKey,
                PaymentMethodType.UPI,
                booking.getTotalAmount(),
                Map.of("vpa", upi.vpa().trim().toLowerCase())
        );
    }
}
