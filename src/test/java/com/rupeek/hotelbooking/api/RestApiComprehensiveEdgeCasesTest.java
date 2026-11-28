package com.rupeek.hotelbooking.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class RestApiComprehensiveEdgeCasesTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void currencyMismatchUnsupportedCurrencyAndInvalidQueryDatesReturn400() throws Exception {
        mockMvc.perform(post("/api/v1/properties/standalone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "ownerName": "Host",
                                  "ownerEmail": "curr@test.com",
                                  "propertyName": "INR Stay",
                                  "location": { "city": "Goa", "locality": "Baga", "address": "Rd 1" },
                                  "starRating": 4,
                                  "roomTypes": [
                                    { "name": "Std", "maxGuests": 2, "totalRooms": 1, "basePricePerNight": 3000, "currency": "INR" }
                                  ]
                                }
                                """))
                .andExpect(status().isCreated());

        LocalDate checkIn = LocalDate.now().plusDays(10);
        LocalDate checkOut = checkIn.plusDays(2);

        // Search in USD against INR room -> 400 VALIDATION_ERROR (currency mismatch)
        mockMvc.perform(post("/api/v1/properties/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 1,
                                  "maxPricePerNight": 100,
                                  "currency": "USD"
                                }
                                """.formatted(checkIn, checkOut)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Unsupported currency on onboarding -> 400
        mockMvc.perform(post("/api/v1/properties/standalone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "ownerName": "Host2",
                                  "ownerEmail": "badcurr@test.com",
                                  "propertyName": "Bad Curr",
                                  "location": { "city": "Goa", "locality": "Baga", "address": "Rd 2" },
                                  "starRating": 4,
                                  "roomTypes": [
                                    { "name": "Std", "maxGuests": 2, "totalRooms": 1, "basePricePerNight": 3000, "currency": "XYZ" }
                                  ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Malformed query date format on GET /search -> 400 MALFORMED_REQUEST
        mockMvc.perform(get("/api/v1/properties/search")
                        .param("checkIn", "not-a-date")
                        .param("checkOut", checkOut.toString())
                        .param("guestCount", "1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void idempotencyKeyInBodyAndPendingPaymentCancellationViaRestWorkEndToEnd() throws Exception {
        MvcResult propRes = mockMvc.perform(post("/api/v1/properties/standalone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "ownerName": "Anya",
                                  "ownerEmail": "anya@stay.com",
                                  "propertyName": "Anya Suites",
                                  "location": { "city": "Mumbai", "locality": "Bandra", "address": "Pali Hill" },
                                  "starRating": 4,
                                  "amenities": ["WIFI"],
                                  "roomTypes": [
                                    { "name": "Suite", "maxGuests": 2, "totalRooms": 1, "basePricePerNight": 5000 }
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode propJson = objectMapper.readTree(propRes.getResponse().getContentAsString());
        String propertyId = propJson.get("id").asText();
        String roomTypeId = propJson.get("roomTypes").get(0).get("id").asText();

        LocalDate checkIn = LocalDate.now().plusDays(12);
        LocalDate checkOut = checkIn.plusDays(2);

        // Booking 1: cancel while still PENDING_PAYMENT -> refund 0 & inventory released
        MvcResult b1Res = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "propertyId": "%s",
                                  "roomTypeId": "%s",
                                  "guestName": "Guest 1",
                                  "guestEmail": "g1@test.com",
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 2
                                }
                                """.formatted(propertyId, roomTypeId, checkIn, checkOut)))
                .andExpect(status().isCreated())
                .andReturn();
        String b1Id = objectMapper.readTree(b1Res.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/v1/bookings/{id}/cancel", b1Id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "reason": "Abandoned checkout" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellation.refundAmount").value(0));

        // Paying a CANCELLED booking -> 409 INVALID_BOOKING_STATE
        mockMvc.perform(post("/api/v1/bookings/{id}/payments", b1Id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "idempotencyKey": "body-key-cancelled",
                                  "instrument": { "methodType": "UPI", "vpa": "g1@okicici" }
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_BOOKING_STATE"));

        // Booking 2: room is free again; pay using idempotencyKey in request body (no header)
        MvcResult b2Res = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "propertyId": "%s",
                                  "roomTypeId": "%s",
                                  "guestName": "Guest 2",
                                  "guestEmail": "g2@test.com",
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 2
                                }
                                """.formatted(propertyId, roomTypeId, checkIn, checkOut)))
                .andExpect(status().isCreated())
                .andReturn();
        String b2Id = objectMapper.readTree(b2Res.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/v1/bookings/{id}/payments", b2Id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "idempotencyKey": "body-only-key-1",
                                  "instrument": { "methodType": "UPI", "vpa": "g2@okhdfc" }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.idempotentReplay").value(false));

        // Replay using same key in header -> still matches body-only-key-1
        mockMvc.perform(post("/api/v1/bookings/{id}/payments", b2Id)
                        .header("Idempotency-Key", "body-only-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "instrument": { "methodType": "UPI", "vpa": "g2@okhdfc" }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentReplay").value(true));

        // Double cancel: first succeeds, second returns 409
        mockMvc.perform(post("/api/v1/bookings/{id}/cancel", b2Id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(post("/api/v1/bookings/{id}/cancel", b2Id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_BOOKING_STATE"));
    }
}
