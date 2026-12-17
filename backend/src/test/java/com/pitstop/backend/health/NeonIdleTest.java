package com.pitstop.backend.health;

import com.pitstop.backend.AbstractApiTest;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** specs/002-neon-compute-burn: let Neon's compute sleep when nobody is using Pit Stop. */
class NeonIdleTest extends AbstractApiTest {

    @Autowired
    private DataSource dataSource;

    @Test
    void poolDrainsToZeroIdleConnections() {
        HikariDataSource hikari = (HikariDataSource) dataSource;
        assertEquals(0, hikari.getMinimumIdle());
        assertEquals(5, hikari.getMaximumPoolSize());
        assertTrue(hikari.getIdleTimeout() <= 60_000);
    }

    @Test
    void healthCheckNeedsNoLogin() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));
    }
}
