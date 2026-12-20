package com.aaharya.shoppingservice;

import com.aaharya.security.ServiceToken;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/internal/shopping")
class InternalShoppingController {
    private final ShoppingService service;
    private final String token;
    InternalShoppingController(ShoppingService service,@Value("${app.service-token}") String token) { this.service=service; this.token=token; }
    record Redemption(String code,BigDecimal total,boolean reverse) {}
    @PostMapping("/redemptions/{id}")
    Map<String,Object> redeem(@RequestHeader(value="X-Service-Token",required=false) String supplied,
        @PathVariable String id,@RequestBody Redemption body) {
        ServiceToken.require(token,supplied); return service.redeem(id,body.code(),body.total(),body.reverse());
    }
    @PostMapping("/validate")
    Map<String,Object> validate(@RequestHeader(value="X-Service-Token",required=false) String supplied,@RequestBody Redemption body) {
        ServiceToken.require(token,supplied); return service.validate(body.code(),body.total());
    }
}
