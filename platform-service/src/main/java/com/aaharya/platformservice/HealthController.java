package com.aaharya.platformservice;

import java.time.Instant;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HealthController {
    @GetMapping("/")
    Map<String,String> root() {
        return Map.of("status","ok","message","vastramira Fashion & Lifestyle API is running","timestamp",Instant.now().toString());
    }
    @GetMapping("/health")
    Map<String,String> health() {
        return Map.of("status","ok","message","vastramira Fashion & Lifestyle API is healthy","timestamp",Instant.now().toString());
    }
}
