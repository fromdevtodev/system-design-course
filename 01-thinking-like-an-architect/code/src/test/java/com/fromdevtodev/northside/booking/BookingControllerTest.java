package com.fromdevtodev.northside.booking;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A rejection is an outcome: Sam gets a clear 409, not a 500. */
@AutoConfigureMockMvc
class BookingControllerTest extends PostgresIntegrationTest {

    private static final String ALEX = bookingJson(1);
    private static final String SAM = bookingJson(2);

    @Autowired
    MockMvc mvc;

    @BeforeEach
    void withTheIndex() {
        createSchema(Design.UNIQUE_INDEX);
    }

    @Test
    void firstRequestIsCreatedAndSecondGetsConflict() throws Exception {
        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content(ALEX))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("active"));

        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content(SAM))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Slot just taken"));
    }

    @Test
    void cancellingFreesTheSlotAgain() throws Exception {
        String body = mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content(ALEX))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(body, "$.id");

        mvc.perform(delete("/bookings/{id}", id)).andExpect(status().isNoContent());

        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content(SAM))
                .andExpect(status().isCreated());
    }

    @Test
    void cancellingAnUnknownBookingIsNotFound() throws Exception {
        mvc.perform(delete("/bookings/{id}", 999_999)).andExpect(status().isNotFound());
    }

    @Test
    void aRequestWithoutATimeIsABadRequest() throws Exception {
        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content("{\"providerId\":1,\"patientId\":1}"))
                .andExpect(status().isBadRequest());
    }

    private static String bookingJson(int patientId) {
        return "{\"providerId\":1,\"patientId\":" + patientId + ",\"startsAt\":\"2030-01-01T10:00:00Z\"}";
    }
}
