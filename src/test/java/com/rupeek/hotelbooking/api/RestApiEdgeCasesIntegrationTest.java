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
class RestApiEdgeCasesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void multiPropertyOwnerLifecycleAllPaymentMethodsAndErrorPaths() throws Exception {
        // 1. Register a GROUP owner and verify duplicate email returns 409
        MvcResult ownerRes = mockMvc.perform(post("/api/v1/owners")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Oberoi Chain",
                                  "email": "chain@oberoi.com",
                                  "type": "GROUP"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String ownerId = objectMapper.readTree(ownerRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/v1/owners")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Duplicate",
                                  "email": "CHAIN@OBEROI.COM",
                                  "type": "GROUP"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));

        // 2. Onboard two properties under the same GROUP owner
        MvcResult prop1Res = mockMvc.perform(post("/api/v1/properties")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "ownerId": "%s",
                                  "name": "Oberoi Bengaluru",
                                  "location": { "city": "Bengaluru", "locality": "MG Road", "address": "37 MG Rd" },
                                  "starRating": 5,
                                  "amenities": ["WIFI", "POOL", "SPA"],
                                  "roomTypes": [
                                    { "name": "Premier", "maxGuests": 2, "totalRooms": 1, "basePricePerNight": 9000, "amenities": ["AC"] }
                                  ]
                                }
                                """.formatted(ownerId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode prop1 = objectMapper.readTree(prop1Res.getResponse().getContentAsString());
        String prop1Id = prop1.get("id").asText();
        String room1Id = prop1.get("roomTypes").get(0).get("id").asText();

        mockMvc.perform(post("/api/v1/properties")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "ownerId": "%s",
                                  "name": "Oberoi Mumbai",
                                  "location": { "city": "Mumbai", "locality": "Nariman Point", "address": "Marine Dr" },
                                  "starRating": 5,
                                  "amenities": ["WIFI", "GYM"],
                                  "roomTypes": [
                                    { "name": "Ocean View", "maxGuests": 3, "totalRooms": 2, "basePricePerNight": 12000 }
                                  ]
                                }
                                """.formatted(ownerId)))
                .andExpect(status().isCreated());

        // Verify GET owner and GET owner properties return both properties
        mockMvc.perform(get("/api/v1/owners/{ownerId}", ownerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.propertyIds.length()").value(2));

        mockMvc.perform(get("/api/v1/owners/{ownerId}/properties", ownerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        LocalDate checkIn = LocalDate.now().plusDays(15);
        LocalDate checkOut = checkIn.plusDays(2);

        // 3. Search with price range filter excludes Oberoi Mumbai (12000) and matches Oberoi Bengaluru (9000)
        mockMvc.perform(get("/api/v1/properties/search")
                        .param("checkIn", checkIn.toString())
                        .param("checkOut", checkOut.toString())
                        .param("guestCount", "2")
                        .param("maxPricePerNight", "11000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].property.id").value(prop1Id));

        // 4. Capacity exceeded -> 400 Bad Request
        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "propertyId": "%s",
                                  "roomTypeId": "%s",
                                  "guestName": "Too Many",
                                  "guestEmail": "many@test.com",
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 4
                                }
                                """.formatted(prop1Id, room1Id, checkIn, checkOut)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // 5. Create booking -> Payment DECLINE via UPI -> releases inventory
        MvcResult failedBookingRes = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "propertyId": "%s",
                                  "roomTypeId": "%s",
                                  "guestName": "Rohan",
                                  "guestEmail": "rohan@test.com",
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 2
                                }
                                """.formatted(prop1Id, room1Id, checkIn, checkOut)))
                .andExpect(status().isCreated())
                .andReturn();
        String failedBookingId = objectMapper.readTree(failedBookingRes.getResponse().getContentAsString()).get("id").asText();

        // Missing idempotency key -> 400
        mockMvc.perform(post("/api/v1/bookings/{id}/payments", failedBookingId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "instrument": { "methodType": "UPI", "vpa": "rohan@okicici" }
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Declined UPI payment -> PAYMENT_FAILED & releases room
        mockMvc.perform(post("/api/v1/bookings/{id}/payments", failedBookingId)
                        .header("Idempotency-Key", "upi-fail-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "instrument": { "methodType": "UPI", "vpa": "fail@okicici" }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("FAILED"))
                .andExpect(jsonPath("$.bookingStatus").value("PAYMENT_FAILED"));

        // Cancelling PAYMENT_FAILED booking -> 409 Conflict
        mockMvc.perform(post("/api/v1/bookings/{id}/cancel", failedBookingId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_BOOKING_STATE"));

        // 6. Rebook released room and pay via WALLET -> CONFIRMED
        MvcResult walletBookingRes = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "propertyId": "%s",
                                  "roomTypeId": "%s",
                                  "guestName": "Priya",
                                  "guestEmail": "priya@test.com",
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 2
                                }
                                """.formatted(prop1Id, room1Id, checkIn, checkOut)))
                .andExpect(status().isCreated())
                .andReturn();
        String walletBookingId = objectMapper.readTree(walletBookingRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/v1/bookings/{id}/payments", walletBookingId)
                        .header("Idempotency-Key", "wallet-pay-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "instrument": {
                                    "methodType": "WALLET",
                                    "walletProvider": "PHONEPE",
                                    "walletAccountId": "priya-999"
                                  }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"));

        // Paying CONFIRMED booking with new key -> 409 Conflict
        mockMvc.perform(post("/api/v1/bookings/{id}/payments", walletBookingId)
                        .header("Idempotency-Key", "wallet-pay-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "instrument": {
                                    "methodType": "WALLET",
                                    "walletProvider": "PHONEPE",
                                    "walletAccountId": "priya-999"
                                  }
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_BOOKING_STATE"));

        // Verify GET booking & GET bookings by property
        mockMvc.perform(get("/api/v1/bookings/{id}", walletBookingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        mockMvc.perform(get("/api/v1/bookings/property/{propertyId}", prop1Id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }
}
