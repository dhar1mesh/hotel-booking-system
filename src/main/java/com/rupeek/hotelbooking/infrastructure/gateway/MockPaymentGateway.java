package com.rupeek.hotelbooking.infrastructure.gateway;

import com.rupeek.hotelbooking.domain.port.PaymentGateway;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Mock third-party payment gateway supporting deterministic decline triggers for testing
 * and manual verification.
 */
public class MockPaymentGateway implements PaymentGateway {

    @Override
    public GatewayChargeResponse charge(GatewayChargeRequest request) {
        Map<String, String> attrs = request.attributes() == null ? Map.of() : request.attributes();

        String failureReason = switch (request.methodType()) {
            case CARD -> evaluateCardDecline(attrs);
            case UPI -> evaluateUpiDecline(attrs);
            case WALLET -> evaluateWalletDecline(attrs);
        };

        if (failureReason != null) {
            return new GatewayChargeResponse(false, null, failureReason);
        }
        return new GatewayChargeResponse(true, "gw-txn-" + UUID.randomUUID(), null);
    }

    @Override
    public GatewayRefundResponse refund(GatewayRefundRequest request) {
        if (request.gatewayTransactionId() != null
                && request.gatewayTransactionId().startsWith("REFUND_FAIL")) {
            return new GatewayRefundResponse(false, null, "Gateway declined refund");
        }
        return new GatewayRefundResponse(true, "gw-ref-" + UUID.randomUUID(), null);
    }

    private String evaluateCardDecline(Map<String, String> attrs) {
        String token = attrs.getOrDefault("cardToken", "").toUpperCase(Locale.ROOT);
        String last4 = attrs.getOrDefault("cardLast4", "");
        if (token.contains("DECLINE") || "0000".equals(last4)) {
            return "Card authorization declined by issuer";
        }
        return null;
    }

    private String evaluateUpiDecline(Map<String, String> attrs) {
        String vpa = attrs.getOrDefault("vpa", "").toLowerCase(Locale.ROOT);
        if (vpa.startsWith("fail@") || vpa.contains("decline")) {
            return "UPI collect request expired or declined";
        }
        return null;
    }

    private String evaluateWalletDecline(Map<String, String> attrs) {
        String account = attrs.getOrDefault("walletAccountId", "").toUpperCase(Locale.ROOT);
        if (account.contains("EMPTY") || account.contains("FAIL")) {
            return "Insufficient wallet balance";
        }
        return null;
    }
}
