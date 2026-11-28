package com.rupeek.hotelbooking.domain.policy.payment;

import com.rupeek.hotelbooking.domain.exception.ValidationException;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.PaymentMethodType;
import com.rupeek.hotelbooking.domain.port.PaymentDetails;
import com.rupeek.hotelbooking.domain.port.PaymentGateway;
import com.rupeek.hotelbooking.domain.port.PaymentMethodHandler;

import java.util.Map;

public class WalletPaymentHandler implements PaymentMethodHandler {

    @Override
    public PaymentMethodType supportedType() {
        return PaymentMethodType.WALLET;
    }

    @Override
    public void validate(PaymentDetails details) {
        if (!(details instanceof WalletPaymentDetails wallet)) {
            throw new ValidationException("Expected WALLET payment details");
        }
        if (wallet.walletProvider() == null || wallet.walletProvider().isBlank()) {
            throw new ValidationException("Wallet provider is required");
        }
        if (wallet.walletAccountId() == null || wallet.walletAccountId().isBlank()) {
            throw new ValidationException("Wallet account id is required");
        }
    }

    @Override
    public PaymentGateway.GatewayChargeRequest toGatewayRequest(
            Booking booking,
            PaymentDetails details,
            String idempotencyKey
    ) {
        WalletPaymentDetails wallet = (WalletPaymentDetails) details;
        return new PaymentGateway.GatewayChargeRequest(
                booking.getId(),
                idempotencyKey,
                PaymentMethodType.WALLET,
                booking.getTotalAmount(),
                Map.of(
                        "walletProvider", wallet.walletProvider().trim().toUpperCase(),
                        "walletAccountId", wallet.walletAccountId().trim()
                )
        );
    }
}
