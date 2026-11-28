# Hotel Booking System — Flows & State Diagrams

## 1. End-to-End Platform Flow

```mermaid
flowchart TD
    subgraph Onboarding["Property Onboarding (Unified Owner Model)"]
        O1["POST /api/v1/owners (INDIVIDUAL or GROUP)"] --> S1["OwnerAndPropertyService.registerOwner"]
        O2["POST /api/v1/properties/standalone"] --> S2["Create INDIVIDUAL OwnerAccount"]
        S2 --> S3["OwnerAndPropertyService.onboardProperty"]
        O3["POST /api/v1/properties"] --> S3
        S1 --> R1[("OwnerAccountRepository")]
        S3 --> R2[("PropertyRepository")]
        S3 --> R1
    end

    subgraph Discovery["Property Discovery & Extensible Filtering"]
        D1["GET or POST /api/v1/properties/search"] --> D2["PropertyDiscoveryService.search"]
        D2 --> D3["Validate checkIn not in past"]
        D3 --> D4["Load active properties from PropertyRepository"]
        D4 --> D5["Check RoomType.canAccommodate & per-night availability"]
        D5 --> D6["Compute price via PricingStrategy (DynamicPricingStrategy)"]
        D6 --> D7["Apply PropertyFilter pipeline (Location, StarRating, PriceRange, Amenities)"]
        D7 --> D8["Sort by price asc, starRating desc, name asc"]
    end

    subgraph BookingFlow["Booking, Payment & Cancellation"]
        B1["POST /api/v1/bookings"] --> B2["BookingService.createBooking"]
        B2 --> L1["Acquire StripedInventoryLockManager (propertyId, roomTypeId)"]
        L1 --> B3{"Available rooms >= roomCount?"}
        B3 -- No --> E1["409 InsufficientInventoryException"]
        B3 -- Yes --> B4["Compute PriceBreakdown & save Booking (PENDING_PAYMENT)"]

        P1["POST /api/v1/bookings/{id}/payments + Idempotency-Key"] --> P2["PaymentService.processPayment"]
        P2 --> P3{"Existing Payment for (bookingId, key)?"}
        P3 -- Yes --> P4["Return cached Payment (idempotentReplay = true)"]
        P3 -- No --> L2["Acquire lock & dispatch PaymentMethodHandler (CARD / UPI / WALLET)"]
        L2 --> GW["PaymentGateway.charge (MockPaymentGateway)"]
        GW -- SUCCEEDED --> P5["Booking.confirmPayment -> CONFIRMED"]
        GW -- FAILED --> P6["Booking.failPayment -> PAYMENT_FAILED (Inventory Released)"]

        C1["POST /api/v1/bookings/{id}/cancel"] --> C2["CancellationService.cancelBooking"]
        C2 --> L3["Acquire lock & check status.isCancellable()"]
        L3 --> C3["Calculate refund via CancellationPolicy (TieredTimeBasedCancellationPolicy)"]
        C3 --> C4{"CONFIRMED and refund > 0?"}
        C4 -- Yes --> C5["PaymentGateway.refund"]
        C4 -- No --> C6["Booking.cancel -> CANCELLED (Inventory Released)"]
        C5 -- Success --> C6
        C5 -- Failure --> E2["502 PaymentProcessingException (Remains CONFIRMED)"]
    end
```

---

## 2. Booking, Idempotent Payment & Cancellation Sequence

```mermaid
sequenceDiagram
    actor Guest
    participant API as BookingController
    participant Lock as StripedInventoryLockManager
    participant BS as BookingService
    participant Avail as InventoryAvailabilityService
    participant PS as PaymentService
    participant GW as PaymentGateway
    participant CS as CancellationService
    participant Policy as CancellationPolicy

    Guest->>API: POST /api/v1/bookings
    API->>BS: createBooking(command)
    BS->>Lock: executeWithLock(propertyId, roomTypeId)
    Lock->>Avail: getAvailableRooms(property, roomType, dateRange)
    Avail-->>Lock: availableRooms >= roomCount
    Lock->>BS: save Booking (PENDING_PAYMENT, holds inventory)
    BS-->>API: 201 Created (BookingResponse)

    Guest->>API: POST /api/v1/bookings/{id}/payments (Idempotency-Key)
    API->>PS: processPayment(command)
    PS->>PS: check idempotencyKey in PaymentRepository
    PS->>Lock: executeWithLock(propertyId, roomTypeId)
    Lock->>GW: charge(GatewayChargeRequest)
    alt Charge Succeeded
        GW-->>Lock: GatewayChargeResponse(success=true)
        Lock->>PS: save Payment(SUCCEEDED) & confirmPayment -> CONFIRMED
    else Charge Failed
        GW-->>Lock: GatewayChargeResponse(success=false)
        Lock->>PS: save Payment(FAILED) & failPayment -> PAYMENT_FAILED (inventory released)
    end
    PS-->>API: 200 OK (PaymentResponse)

    Guest->>API: POST /api/v1/bookings/{id}/payments (same Idempotency-Key)
    API->>PS: processPayment(command)
    PS-->>API: 200 OK (idempotentReplay=true, no gateway call)

    Guest->>API: POST /api/v1/bookings/{id}/cancel
    API->>CS: cancelBooking(command)
    CS->>Lock: executeWithLock(propertyId, roomTypeId)
    Lock->>Policy: calculateRefund(booking, now)
    Policy-->>Lock: refundAmount
    opt CONFIRMED and refundAmount > 0
        Lock->>GW: refund(GatewayRefundRequest)
        GW-->>Lock: GatewayRefundResponse(success=true)
    end
    Lock->>CS: booking.cancel -> CANCELLED (inventory released)
    CS-->>API: 200 OK (BookingResponse)
```

---

## 3. Booking Lifecycle State Machine

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT : createBooking (holds inventory)

    PENDING_PAYMENT --> CONFIRMED : Payment SUCCEEDED (holds inventory)
    PENDING_PAYMENT --> PAYMENT_FAILED : Payment FAILED (releases inventory)
    PENDING_PAYMENT --> CANCELLED : cancelBooking, 0 refund (releases inventory)

    CONFIRMED --> CANCELLED : cancelBooking + CancellationPolicy refund (releases inventory)

    PAYMENT_FAILED --> [*]
    CANCELLED --> [*]
```
