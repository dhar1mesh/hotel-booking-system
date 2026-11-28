# Hotel Booking System

Backend service for property onboarding, availability search, room booking, payments, and cancellations built with Java 21 and Spring Boot.

## Running locally

Requires Java 21 (or 17+). The Gradle wrapper is included.

```bash
# Run unit and integration tests
./gradlew test

# Start the API server (defaults to port 8080)
./gradlew bootRun

# If port 8080 is already taken, pass a different port
./gradlew bootRun --args='--server.port=8083'
```

Once the server is up, Swagger UI is available at `http://localhost:8080/swagger-ui.html` (adjust the port if overridden) and the OpenAPI JSON at `/v3/api-docs`.

## Package layout

I kept all domain models, business rules, and application use cases free of Spring and persistence dependencies so everything can be tested directly and wired in `HotelBookingConfig`.

```text
src/main/java/com/rupeek/hotelbooking
├── domain
│   ├── model          # OwnerAccount, Property, RoomType, Booking, Payment, Money, DateRange, Location
│   ├── exception      # Domain exceptions mapped to HTTP status codes
│   ├── port           # Repository, lock, filter, pricing, cancellation, and payment interfaces
│   └── policy         # Concrete filters, pricing strategies, cancellation rules, and payment handlers
├── application        # Use-case services (onboarding, availability, discovery, booking, payment, cancel)
├── infrastructure     # In-memory ConcurrentHashMap stores, striped locks, MockPaymentGateway
├── config             # Spring bean wiring and OpenAPI setup
└── api                # REST controllers, request/response records, GlobalExceptionHandler
```

Sequence and state diagrams are in [FLOW.md](FLOW.md).

## Design choices

**Single and multi-property owners share one path.**  
An `OwnerAccount` can be `INDIVIDUAL` or `GROUP` and owns `1..N` properties. `POST /api/v1/properties/standalone` is just a convenience endpoint that creates an `INDIVIDUAL` owner and calls the same `onboardProperty` method—there is no separate code path for standalone stays.

**Half-open dates and per-night inventory checks.**  
`DateRange` treats stays as `[checkIn, checkOut)`, so a checkout on Dec 12 and a check-in on Dec 12 do not conflict. Availability checks count booked rooms per night across the requested window and subtract the peak night from `totalRooms`, rather than summing all overlapping bookings.

**Per-room-type locking.**  
`BookingService`, `PaymentService`, and `CancellationService` run mutations inside `StripedInventoryLockManager` keyed by `(propertyId, roomTypeId)`. Concurrent bookings for the same room type are serialized without blocking unrelated properties or room categories.

**Booking lifecycle and inventory holds.**  
Bookings start in `PENDING_PAYMENT` and hold inventory right away. A successful payment moves the booking to `CONFIRMED`; a failed payment moves it to `PAYMENT_FAILED` and releases the hold immediately. Cancelling either `PENDING_PAYMENT` or `CONFIRMED` transitions to `CANCELLED` and frees the inventory back up for discovery.

**Pluggable policies and filters.**  
- Search filters implement `PropertyFilter` and run as a pipeline in `PropertyDiscoveryService`, so adding a new filter doesn't touch search orchestration.
- `PricingStrategy` defaults to `DynamicPricingStrategy` (+20% on Fri/Sat nights, +15% when occupancy is >= 70%), with `BasePricingStrategy` also available.
- `CancellationPolicy` defaults to `TieredTimeBasedCancellationPolicy` (>= 48h before 14:00 check-in: 100% refund, 24–48h: 50%, < 24h: 0%; unpaid bookings get 0). `FullRefundCancellationPolicy` is also included.
- `CARD`, `UPI`, and `WALLET` implement `PaymentMethodHandler` behind a `PaymentGateway` interface (`MockPaymentGateway` in this setup).

**Idempotent payments.**  
`PaymentService` tracks `(bookingId, idempotencyKey)` (via the `Idempotency-Key` header or request body field). Retrying with the same key returns the original payment outcome without calling the gateway again.

## Assumptions & test hooks

- **Storage**: Uses in-memory `ConcurrentHashMap` repositories behind repository interfaces, so data resets on restart.
- **Currency**: Defaults to `INR` when omitted; mixing currencies in a search or calculation is rejected.
- **Failed payments**: Rather than keeping inventory locked indefinitely on a declined charge, `PAYMENT_FAILED` releases the rooms and expects a fresh booking.
- **Triggering mock declines** when testing via REST/Swagger:
  - `CARD`: `cardLast4 = "0000"` or `cardToken` containing `DECLINE`
  - `UPI`: `vpa` starting with `fail@` or containing `decline`
  - `WALLET`: `walletAccountId` containing `EMPTY` or `FAIL`

## Endpoints

| Action | Endpoint |
| :--- | :--- |
| Register owner | `POST /api/v1/owners` |
| Get owner / properties | `GET /api/v1/owners/{ownerId}`, `GET /api/v1/owners/{ownerId}/properties` |
| Onboard property (existing owner) | `POST /api/v1/properties` |
| Onboard standalone property | `POST /api/v1/properties/standalone` |
| Search available properties | `POST /api/v1/properties/search` or `GET /api/v1/properties/search` |
| Create booking | `POST /api/v1/bookings` |
| Pay for booking | `POST /api/v1/bookings/{bookingId}/payments` |
| Cancel booking | `POST /api/v1/bookings/{bookingId}/cancel` |

## What I'd add next

- A background expiry job (TTL) to automatically release `PENDING_PAYMENT` holds that are abandoned without paying or cancelling.
- Backing the repository and lock interfaces with PostgreSQL (`@Version` / row-level locks on per-date inventory) and Redis for multi-instance deployments.
- Transactional outbox events for async notifications and refund reconciliation.
