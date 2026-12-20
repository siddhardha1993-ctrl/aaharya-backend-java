package com.aaharya.ordersservice;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name="identity-service",contextId="analyticsIdentityClient")
interface AnalyticsIdentityClient {
    @GetMapping("/internal/identity/analytics/users")
    List<Map<String,Object>> users(@RequestParam("from") Instant from,@RequestParam("to") Instant to,
        @RequestHeader("X-Service-Token") String token);
}

@FeignClient(name="assistance-service",contextId="tryOnAnalyticsClient")
interface TryOnAnalyticsClient {
    @GetMapping("/internal/analytics/try-ons")
    List<Map<String,Object>> tryOns(@RequestParam("from") Instant from,@RequestParam("to") Instant to,
        @RequestHeader("X-Service-Token") String token);
}
