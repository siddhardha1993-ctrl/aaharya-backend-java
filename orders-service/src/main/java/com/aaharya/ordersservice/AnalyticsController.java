package com.aaharya.ordersservice;

import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/superadmin/analytics")
class AnalyticsController {
    private final DashboardAnalyticsService analytics;
    AnalyticsController(DashboardAnalyticsService analytics) { this.analytics=analytics; }

    @GetMapping
    Map<String,Object> get(@RequestParam(required=false) String from,@RequestParam(required=false) String to,
        @RequestParam(defaultValue="daily") String granularity,@RequestParam(required=false) String vendorId,
        @AuthenticationPrincipal Jwt jwt) {
        return analytics.get(from,to,granularity,vendorId,new DashboardAnalyticsService.JwtActor(jwt.getSubject(),jwt.getClaimAsString("role")));
    }
}
