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
class RestApiValidationAndEdgeCasesTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void beanValidationMalformedJsonAndNotFoundEndpointsReturnStructuredErrors() throws Exception {
        // Blank fields & invalid email -> 400 with field error details
        mockMvc.perform(post("/api/v1/owners")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "",
                                  "email": "bad-email",
                                  "type": "INDIVIDUAL"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.length()").value(2));

        // Malformed enum/JSON -> 400 MALFORMED_REQUEST
        mockMvc.perform(post("/api/v1/owners")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Alice",
                                  "email": "alice@test.com",
                                  "type": "UNKNOWN_TYPE"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        // Invalid price range in search -> 400 VALIDATION_ERROR
        LocalDate d1 = LocalDate.now().plusDays(5);
        LocalDate d2 = d1.plusDays(2);
        mockMvc.perform(post("/api/v1/properties/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 1,
                                  "minPricePerNight": 5000,
                                  "maxPricePerNight": 2000
                                }
                                """.formatted(d1, d2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // 404 across all resource endpoints
        mockMvc.perform(get("/api/v1/owners/missing-id")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/owners/missing-id/properties")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/bookings/missing-id")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/bookings/property/missing-id")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/bookings/missing-id/cancel")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/bookings/missing-id/payments")
                        .header("Idempotency-Key", "k-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "instrument": { "methodType": "UPI", "vpa": "a@okicici" } }
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void backToBackBookingsSucceedWhileOverlappingFailsAndDeclinesReleaseInventory() throws Exception {
        MvcResult propRes = mockMvc.perform(post("/api/v1/properties/standalone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "ownerName": "Kabir",
                                  "ownerEmail": "kabir@stay.com",
                                  "propertyName": "Kabir Loft",
                                  "location": { "city": "Jaipur", "locality": "C-Scheme", "address": "Ashok Marg" },
                                  "starRating": 4,
                                  "amenities": ["WIFI"],
                                  "roomTypes": [
                                    { "name": "Loft", "maxGuests": 2, "totalRooms": 1, "basePricePerNight": 3500 }
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode propJson = objectMapper.readTree(propRes.getResponse().getContentAsString());
        String propertyId = propJson.get("id").asText();
        String roomTypeId = propJson.get("roomTypes").get(0).get("id").asText();

        LocalDate d5 = LocalDate.now().plusDays(5);
        LocalDate d7 = LocalDate.now().plusDays(7);
        LocalDate d9 = LocalDate.now().plusDays(9);
        LocalDate d6 = LocalDate.now().plusDays(6);
        LocalDate d8 = LocalDate.now().plusDays(8);

        // Booking 1: [D+5, D+7)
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
                                """.formatted(propertyId, roomTypeId, d5, d7)))
                .andExpect(status().isCreated())
                .andReturn();
        String b1Id = objectMapper.readTree(b1Res.getResponse().getContentAsString()).get("id").asText();

        // Back-to-back Booking 2: [D+7, D+9) -> succeeds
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
                                """.formatted(propertyId, roomTypeId, d7, d9)))
                .andExpect(status().isCreated())
                .andReturn();
        String b2Id = objectMapper.readTree(b2Res.getResponse().getContentAsString()).get("id").asText();

        // Overlapping Booking 3: [D+6, D+8) -> 409 Conflict
        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "propertyId": "%s",
                                  "roomTypeId": "%s",
                                  "guestName": "Guest 3",
                                  "guestEmail": "g3@test.com",
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 2
                                }
                                """.formatted(propertyId, roomTypeId, d6, d8)))
                .andExpect(status().isConflict());

        // Card decline on Booking 1 -> PAYMENT_FAILED & releases [D+5, D+7)
        mockMvc.perform(post("/api/v1/bookings/{id}/payments", b1Id)
                        .header("Idempotency-Key", "card-decline-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "instrument": {
                                    "methodType": "CARD",
                                    "cardLast4": "0000",
                                    "cardNetwork": "MASTERCARD",
                                    "cardToken": "tok_ok"
                                  }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("FAILED"))
                .andExpect(jsonPath("$.bookingStatus").value("PAYMENT_FAILED"));

        // Wallet decline on Booking 2 -> PAYMENT_FAILED & releases [D+7, D+9)
        mockMvc.perform(post("/api/v1/bookings/{id}/payments", b2Id)
                        .header("Idempotency-Key", "wallet-decline-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "instrument": {
                                    "methodType": "WALLET",
                                    "walletProvider": "PAYTM",
                                    "walletAccountId": "EMPTY_ACC"
                                  }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("FAILED"))
                .andExpect(jsonPath("$.bookingStatus").value("PAYMENT_FAILED"));

        // Now [D+6, D+8) is bookable, and can be cancelled with empty request body
        MvcResult b3Res = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "propertyId": "%s",
                                  "roomTypeId": "%s",
                                  "guestName": "Guest 3",
                                  "guestEmail": "g3@test.com",
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 2
                                }
                                """.formatted(propertyId, roomTypeId, d6, d8)))
                .andExpect(status().isCreated())
                .andReturn();
        String b3Id = objectMapper.readTree(b3Res.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/v1/bookings/{id}/cancel", b3Id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellation.reason").value("Guest requested cancellation"));
    }
}
