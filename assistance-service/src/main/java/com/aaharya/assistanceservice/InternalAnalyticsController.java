package com.aaharya.assistanceservice;

import com.aaharya.security.ServiceToken;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/analytics")
class InternalAnalyticsController {
    private final JdbcTemplate db;
    private final String token;
    InternalAnalyticsController(JdbcTemplate db,@Value("${app.service-token}") String token) { this.db=db; this.token=token; }

    @GetMapping("/try-ons")
    List<Map<String,Object>> tryOns(@RequestHeader(value="X-Service-Token",required=false) String supplied,
                                    @RequestParam Instant from,@RequestParam Instant to) {
        ServiceToken.require(token,supplied);
        return db.queryForList("select user_id as \"user\",product_id as \"product\",status,created_at as \"createdAt\" from virtual_try_on_requests where created_at>=? and created_at<=?",from,to);
    }
}
