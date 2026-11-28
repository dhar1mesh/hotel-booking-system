package com.rupeek.hotelbooking.api.controller;

import com.rupeek.hotelbooking.api.dto.BookingDtos.BookingResponse;
import com.rupeek.hotelbooking.api.dto.BookingDtos.CancelBookingRequest;
import com.rupeek.hotelbooking.api.dto.BookingDtos.CreateBookingRequest;
import com.rupeek.hotelbooking.api.dto.BookingDtos.PaymentResponse;
import com.rupeek.hotelbooking.api.dto.BookingDtos.ProcessPaymentRequest;
import com.rupeek.hotelbooking.application.BookingService;
import com.rupeek.hotelbooking.application.BookingService.CreateBookingCommand;
import com.rupeek.hotelbooking.application.CancellationService;
import com.rupeek.hotelbooking.application.CancellationService.CancelBookingCommand;
import com.rupeek.hotelbooking.application.PaymentService;
import com.rupeek.hotelbooking.application.PaymentService.PaymentOutcome;
import com.rupeek.hotelbooking.application.PaymentService.ProcessPaymentCommand;
import com.rupeek.hotelbooking.domain.model.Booking;
import com.rupeek.hotelbooking.domain.model.DateRange;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/bookings")
@Tag(name = "Bookings", description = "Create bookings, process idempotent payments, and handle cancellations")
public class BookingController {

    private final BookingService bookingService;
    private final PaymentService paymentService;
    private final CancellationService cancellationService;

    public BookingController(
            BookingService bookingService,
            PaymentService paymentService,
            CancellationService cancellationService
    ) {
        this.bookingService = bookingService;
        this.paymentService = paymentService;
        this.cancellationService = cancellationService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a booking for a property and room type")
    public BookingResponse createBooking(@Valid @RequestBody CreateBookingRequest request) {
        int roomCount = request.roomCount() == null ? 1 : request.roomCount();
        Booking booking = bookingService.createBooking(new CreateBookingCommand(
                request.propertyId(),
                request.roomTypeId(),
                request.guestName(),
                request.guestEmail(),
                new DateRange(request.checkIn(), request.checkOut()),
                request.guestCount(),
                roomCount
        ));
        return BookingResponse.from(booking);
    }

    @GetMapping("/{bookingId}")
    @Operation(summary = "Get booking details")
    public BookingResponse getBooking(@PathVariable String bookingId) {
        return BookingResponse.from(bookingService.getBooking(bookingId));
    }

    @GetMapping("/property/{propertyId}")
    @Operation(summary = "List all bookings for a property")
    public List<BookingResponse> listPropertyBookings(@PathVariable String propertyId) {
        return bookingService.listBookingsForProperty(propertyId).stream()
                .map(BookingResponse::from)
                .toList();
    }

    @PostMapping("/{bookingId}/payments")
    @Operation(summary = "Process payment for a booking (supports Idempotency-Key)")
    public PaymentResponse payForBooking(
            @PathVariable String bookingId,
            @RequestHeader(value = "Idempotency-Key", required = false) String headerIdempotencyKey,
            @Valid @RequestBody ProcessPaymentRequest request
    ) {
        String idempotencyKey = (headerIdempotencyKey != null && !headerIdempotencyKey.isBlank())
                ? headerIdempotencyKey
                : request.idempotencyKey();

        PaymentOutcome outcome = paymentService.processPayment(new ProcessPaymentCommand(
                bookingId,
                idempotencyKey,
                request.instrument().toDomain()
        ));
        return PaymentResponse.from(outcome.payment(), outcome.booking(), outcome.idempotentReplay());
    }

    @PostMapping("/{bookingId}/cancel")
    @Operation(summary = "Cancel a booking, apply refund policy, and release inventory")
    public BookingResponse cancelBooking(
            @PathVariable String bookingId,
            @RequestBody(required = false) CancelBookingRequest request
    ) {
        String reason = request == null ? null : request.reason();
        Booking cancelled = cancellationService.cancelBooking(new CancelBookingCommand(bookingId, reason));
        return BookingResponse.from(cancelled);
    }
}
