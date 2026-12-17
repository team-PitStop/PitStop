package com.pitstop.backend.health;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * specs/002-neon-compute-burn: a health check for uptime monitors that never
 * touches the database, so pinging it can't keep Neon awake.
 */
@RestController
public class HealthController {

    @GetMapping(path = "/api/health", produces = "text/plain")
    public String health() {
        return "ok";
    }
}
