package com.rupeek.hotelbooking.api.dto;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.BookingStatus;
import com.rupeek.hotelbooking.domain.model.CancellationDetails;
import com.rupeek.hotelbooking.domain.model.Payment;
import com.rupeek.hotelbooking.domain.model.PaymentMethodType;
import com.rupeek.hotelbooking.domain.model.PaymentStatus;
import com.rupeek.hotelbooking.domain.model.PriceBreakdown;
import com.rupeek.hotelbooking.domain.policy.payment.CardPaymentDetails;
import com.rupeek.hotelbooking.domain.policy.payment.UpiPaymentDetails;
import com.rupeek.hotelbooking.domain.policy.payment.WalletPaymentDetails;
import com.rupeek.hotelbooking.domain.port.PaymentDetails;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class BookingDtos {

    private BookingDtos() {
    }

    public record CreateBookingRequest(
            @NotBlank String propertyId,
            @NotBlank String roomTypeId,
            @NotBlank String guestName,
            @NotBlank @Email String guestEmail,
            @NotNull LocalDate checkIn,
            @NotNull LocalDate checkOut,
            @Min(1) int guestCount,
            Integer roomCount
    ) {
    }

    public record BookingResponse(
            String id,
            String propertyId,
            String roomTypeId,
            String guestName,
            String guestEmail,
            LocalDate checkIn,
            LocalDate checkOut,
            int nights,
            int guestCount,
            int roomCount,
            BigDecimal baseAmount,
            BigDecimal dynamicAdjustment,
            BigDecimal totalAmount,
            String currency,
            String pricingStrategy,
            BookingStatus status,
            String paymentId,
            CancellationResponse cancellation,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static BookingResponse from(Booking b) {
            PriceBreakdown pb = b.getPriceBreakdown();
            CancellationDetails cd = b.getCancellationDetails();
            CancellationResponse cancelResp = cd == null ? null : new CancellationResponse(
                    cd.reason(),
                    cd.cancelledAt(),
                    cd.refundAmount().amount(),
                    cd.refundAmount().currency().getCurrencyCode(),
                    cd.policyApplied()
            );
            return new BookingResponse(
                    b.getId(),
                    b.getPropertyId(),
                    b.getRoomTypeId(),
                    b.getGuestName(),
                    b.getGuestEmail(),
                    b.getDateRange().checkIn(),
                    b.getDateRange().checkOut(),
                    b.getDateRange().nights(),
                    b.getGuestCount(),
                    b.getRoomCount(),
                    pb.baseAmount().amount(),
                    pb.dynamicAdjustment().amount(),
                    pb.totalAmount().amount(),
                    pb.totalAmount().currency().getCurrencyCode(),
                    pb.pricingStrategyName(),
                    b.getStatus(),
                    b.getPaymentId(),
                    cancelResp,
                    b.getCreatedAt(),
                    b.getUpdatedAt()
            );
        }
    }

    public record CancellationResponse(
            String reason,
            Instant cancelledAt,
            BigDecimal refundAmount,
            String currency,
            String policyApplied
    ) {
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "methodType")
    @JsonSubTypes({
            @JsonSubTypes.Type(value = CardPayload.class, name = "CARD"),
            @JsonSubTypes.Type(value = UpiPayload.class, name = "UPI"),
            @JsonSubTypes.Type(value = WalletPayload.class, name = "WALLET")
    })
    public interface PaymentInstrumentPayload {
        PaymentDetails toDomain();
    }

    public record CardPayload(
            String cardLast4,
            String cardNetwork,
            String cardToken
    ) implements PaymentInstrumentPayload {
        @Override
        public PaymentDetails toDomain() {
            return new CardPaymentDetails(cardLast4, cardNetwork, cardToken);
        }
    }

    public record UpiPayload(String vpa) implements PaymentInstrumentPayload {
        @Override
        public PaymentDetails toDomain() {
            return new UpiPaymentDetails(vpa);
        }
    }

    public record WalletPayload(
            String walletProvider,
            String walletAccountId
    ) implements PaymentInstrumentPayload {
        @Override
        public PaymentDetails toDomain() {
            return new WalletPaymentDetails(walletProvider, walletAccountId);
        }
    }

    public record ProcessPaymentRequest(
            String idempotencyKey,
            @NotNull @Valid PaymentInstrumentPayload instrument
    ) {
    }

    public record PaymentResponse(
            String paymentId,
            String bookingId,
            String idempotencyKey,
            PaymentMethodType methodType,
            BigDecimal amount,
            String currency,
            PaymentStatus paymentStatus,
            BookingStatus bookingStatus,
            String gatewayTransactionId,
            String failureReason,
            boolean idempotentReplay,
            Instant createdAt
    ) {
        public static PaymentResponse from(Payment payment, Booking booking, boolean replay) {
            return new PaymentResponse(
                    payment.id(),
                    payment.bookingId(),
                    payment.idempotencyKey(),
                    payment.methodType(),
                    payment.amount().amount(),
                    payment.amount().currency().getCurrencyCode(),
                    payment.status(),
                    booking.getStatus(),
                    payment.gatewayTransactionId(),
                    payment.failureReason(),
                    replay,
                    payment.createdAt()
            );
        }
    }

    public record CancelBookingRequest(String reason) {
    }
}
