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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class HotelBookingControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void endToEndRestFlowForDiscoveryBookingPaymentAndCancellation() throws Exception {
        // 1. Register a GROUP owner and onboard a property
        MvcResult ownerRes = mockMvc.perform(post("/api/v1/owners")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Taj Group",
                                  "email": "taj@hotels.com",
                                  "type": "GROUP"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("GROUP"))
                .andReturn();
        String ownerId = objectMapper.readTree(ownerRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult propRes = mockMvc.perform(post("/api/v1/properties")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "ownerId": "%s",
                                  "name": "Taj MG Road",
                                  "location": {
                                    "city": "Bengaluru",
                                    "locality": "MG Road",
                                    "address": "41/3 Mahatma Gandhi Rd",
                                    "country": "India"
                                  },
                                  "starRating": 5,
                                  "amenities": ["WIFI", "POOL", "BREAKFAST"],
                                  "roomTypes": [
                                    {
                                      "name": "Executive Room",
                                      "description": "City view",
                                      "maxGuests": 2,
                                      "totalRooms": 1,
                                      "basePricePerNight": 7000,
                                      "currency": "INR",
                                      "amenities": ["AC"]
                                    }
                                  ]
                                }
                                """.formatted(ownerId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode propJson = objectMapper.readTree(propRes.getResponse().getContentAsString());
        String propertyId = propJson.get("id").asText();
        String roomTypeId = propJson.get("roomTypes").get(0).get("id").asText();

        // 2. Also onboard a standalone property via unified path
        mockMvc.perform(post("/api/v1/properties/standalone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "ownerName": "Meera Boutique",
                                  "ownerEmail": "meera@stay.com",
                                  "propertyName": "Meera Villa",
                                  "location": {
                                    "city": "Bengaluru",
                                    "locality": "Koramangala",
                                    "address": "4th Block",
                                    "country": "India"
                                  },
                                  "starRating": 3,
                                  "amenities": ["WIFI"],
                                  "roomTypes": [
                                    {
                                      "name": "Studio",
                                      "maxGuests": 2,
                                      "totalRooms": 2,
                                      "basePricePerNight": 3000
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Meera Villa"));

        LocalDate checkIn = LocalDate.now().plusDays(10);
        LocalDate checkOut = checkIn.plusDays(2);

        // 3. Search with star rating + locality + amenities filter -> returns only Taj MG Road
        mockMvc.perform(post("/api/v1/properties/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "city": "Bengaluru",
                                  "locality": "MG Road",
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 2,
                                  "minStarRating": 5,
                                  "requiredAmenities": ["WIFI", "POOL", "AC"]
                                }
                                """.formatted(checkIn, checkOut)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].property.id").value(propertyId))
                .andExpect(jsonPath("$[0].availableRoomOptions[0].availableRooms").value(1));

        // 4. Create booking
        MvcResult bookingRes = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "propertyId": "%s",
                                  "roomTypeId": "%s",
                                  "guestName": "Arjun Mehta",
                                  "guestEmail": "arjun@example.com",
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 2
                                }
                                """.formatted(propertyId, roomTypeId, checkIn, checkOut)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andReturn();
        String bookingId = objectMapper.readTree(bookingRes.getResponse().getContentAsString()).get("id").asText();

        // 5. Attempting overlapping booking returns 409 Conflict
        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "propertyId": "%s",
                                  "roomTypeId": "%s",
                                  "guestName": "Other Guest",
                                  "guestEmail": "other@example.com",
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 1
                                }
                                """.formatted(propertyId, roomTypeId, checkIn, checkOut)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_INVENTORY"));

        // 6. Pay via CARD with Idempotency-Key header
        mockMvc.perform(post("/api/v1/bookings/{id}/payments", bookingId)
                        .header("Idempotency-Key", "pay-req-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "instrument": {
                                    "methodType": "CARD",
                                    "cardLast4": "4242",
                                    "cardNetwork": "VISA",
                                    "cardToken": "tok_visa_valid"
                                  }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.idempotentReplay").value(false));

        // 7. Replay payment -> idempotentReplay = true
        mockMvc.perform(post("/api/v1/bookings/{id}/payments", bookingId)
                        .header("Idempotency-Key", "pay-req-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "instrument": {
                                    "methodType": "CARD",
                                    "cardLast4": "4242",
                                    "cardNetwork": "VISA",
                                    "cardToken": "tok_visa_valid"
                                  }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentReplay").value(true));

        // 8. Cancel booking -> 100% refund & inventory becomes discoverable again
        mockMvc.perform(post("/api/v1/bookings/{id}/cancel", bookingId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "reason": "Travel postponed"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellation.policyApplied").value("TIERED_TIME_BASED"));

        MvcResult searchAfterCancel = mockMvc.perform(get("/api/v1/properties/search")
                        .param("city", "Bengaluru")
                        .param("locality", "MG Road")
                        .param("checkIn", checkIn.toString())
                        .param("checkOut", checkOut.toString())
                        .param("guestCount", "2"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode afterJson = objectMapper.readTree(searchAfterCancel.getResponse().getContentAsString());
        assertThat(afterJson).hasSize(1);
        assertThat(afterJson.get(0).get("availableRoomOptions").get(0).get("availableRooms").asInt()).isEqualTo(1);
    }

    @Test
    void validationAndNotFoundErrorsReturnCleanStatusCodes() throws Exception {
        mockMvc.perform(get("/api/v1/properties/non-existent-id"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        mockMvc.perform(post("/api/v1/properties/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "checkIn": "%s",
                                  "checkOut": "%s",
                                  "guestCount": 2
                                }
                                """.formatted(LocalDate.now().plusDays(5), LocalDate.now().plusDays(3))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
