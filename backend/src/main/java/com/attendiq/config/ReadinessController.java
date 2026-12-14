package com.attendiq.config;

import org.springframework.boot.actuate.health.HealthComponent;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class ReadinessController {

    public static final String PATH = "/api/v1/readiness";

    private final ApplicationAvailability availability;
    private final HealthEndpoint healthEndpoint;

    public ReadinessController(ApplicationAvailability availability, HealthEndpoint healthEndpoint) {
        this.availability = availability;
        this.healthEndpoint = healthEndpoint;
    }

    @GetMapping(PATH)
    public ResponseEntity<Map<String, String>> readiness() {
        if (availability.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC) {
            HealthComponent database = healthEndpoint.healthForPath("db");
            if (database != null && Status.UP.equals(database.getStatus())) {
                return ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(Map.of("status", "UP"));
            }
        }

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("status", "OUT_OF_SERVICE"));
    }
}
