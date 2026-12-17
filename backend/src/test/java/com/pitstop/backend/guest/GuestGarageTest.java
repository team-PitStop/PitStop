package com.pitstop.backend.guest;

import com.pitstop.backend.AbstractApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** specs/001-guest-garage. */
class GuestGarageTest extends AbstractApiTest {

    @Autowired GuestService guestService;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void resetLimits() {
        guestService.resetLimits();
    }

    private String startGuest() throws Exception {
        String body = mockMvc.perform(post("/api/auth/guest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guest").value(true))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    private long guestId() {
        return jdbc.queryForObject("SELECT id FROM users WHERE guest", Long.class);
    }

    @Test
    void guestGetsPrivateSampleGarage() throws Exception {
        String token = startGuest();
        mockMvc.perform(get("/api/vehicles/grid").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.guest").value(true));
        long id = guestId();
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM service_entries WHERE created_by = ?", Integer.class, id));
        assertEquals(2, jdbc.queryForObject(
                "SELECT COUNT(*) FROM upcoming_maintenance u JOIN vehicles v ON v.id = u.vehicle_id WHERE v.user_id = ?",
                Integer.class, id));
    }

    @Test
    void twoGuestsNeverSeeEachOther() throws Exception {
        String a = startGuest();
        String b = startGuest();
        mockMvc.perform(get("/api/vehicles/grid").header("Authorization", bearer(a)))
                .andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(get("/api/vehicles/grid").header("Authorization", bearer(b)))
                .andExpect(jsonPath("$.length()").value(1));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM vehicles", Integer.class));
    }

    @Test
    void registerConvertsGuestInPlace() throws Exception {
        String token = startGuest();
        long id = guestId();
        String body = mockMvc.perform(post("/api/auth/register")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", "kept@example.com", "password", "password1"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String newToken = objectMapper.readTree(body).get("token").asText();
        assertEquals(id, jdbc.queryForObject("SELECT id FROM users WHERE email = 'kept@example.com'", Long.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE guest", Integer.class));
        mockMvc.perform(get("/api/vehicles/grid").header("Authorization", bearer(newToken)))
                .andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", "kept@example.com", "password", "password1"))))
                .andExpect(status().isOk());
    }

    @Test
    void guestCannotShare() throws Exception {
        registerUser("friend@example.com", "password1");
        String token = startGuest();
        long vehicleId = jdbc.queryForObject("SELECT id FROM vehicles", Long.class);
        mockMvc.perform(post("/api/vehicles/" + vehicleId + "/share")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", "friend@example.com"))))
                .andExpect(status().isForbidden());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM vehicle_shares", Integer.class));
    }

    @Test
    void guestVehicleLimit() throws Exception {
        String token = startGuest();
        createVehicle(token, "Ford", "Focus", 2015, 90000);
        mockMvc.perform(post("/api/vehicles")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("make", "Kia", "model", "Rio", "year", 2020, "mileage", 1000))))
                .andExpect(status().isForbidden());
    }

    @Test
    void sixthGuestFromOneIpIsRefused() throws Exception {
        for (int i = 0; i < GuestService.STARTS_PER_IP_PER_HOUR; i++) startGuest();
        mockMvc.perform(post("/api/auth/guest")).andExpect(status().isTooManyRequests());
    }

    @Test
    void cannotRegisterWithGuestDomain() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", "x@" + GuestService.EMAIL_DOMAIN, "password", "password1"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void expiredGuestsArePurgedRealUsersKept() throws Exception {
        registerUser("real@example.com", "password1");
        startGuest();
        jdbc.update("UPDATE users SET guest_expires_at = now() - interval '1 minute' WHERE guest");
        assertEquals(1, guestService.purgeExpired());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM vehicles", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM service_entries", Integer.class));
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = 'real@example.com'", Integer.class) == 1);
    }
}
