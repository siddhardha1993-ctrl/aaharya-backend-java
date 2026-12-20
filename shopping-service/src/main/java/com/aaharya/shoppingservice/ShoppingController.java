package com.aaharya.shoppingservice;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
class ShoppingController {
    private final ShoppingService service;
    ShoppingController(ShoppingService service) { this.service=service; }
    record Validate(String code,BigDecimal orderTotal) {}
    record Product(String productId) {}
    private String user(Jwt jwt) { return jwt.getSubject(); }
    @GetMapping("/wishlist")
    Map<String,Object> wishlist(@AuthenticationPrincipal Jwt jwt) { return service.wishlist(user(jwt),null,"get"); }
    @PostMapping("/wishlist/toggle") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> toggle(@RequestBody Product p,@AuthenticationPrincipal Jwt jwt) { return service.wishlist(user(jwt),p.productId(),"toggle"); }
    @PostMapping("/wishlist/add") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> add(@RequestBody Product p,@AuthenticationPrincipal Jwt jwt) { return service.wishlist(user(jwt),p.productId(),"add"); }
    @DeleteMapping("/wishlist/remove/{product}")
    Map<String,Object> remove(@PathVariable String product,@AuthenticationPrincipal Jwt jwt) { return service.wishlist(user(jwt),product,"remove"); }
    @DeleteMapping("/wishlist/clear")
    Map<String,Object> clear(@AuthenticationPrincipal Jwt jwt) { return service.wishlist(user(jwt),null,"clear"); }
    @GetMapping("/coupons")
    List<Map<String,Object>> coupons(@RequestParam(defaultValue="false") boolean includeInactive) { return service.all(includeInactive); }
    @GetMapping("/coupons/{id}")
    Map<String,Object> coupon(@PathVariable String id) { return service.one(id); }
    @PostMapping("/coupons") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> create(@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.save(null,body,jwt); }
    @PutMapping("/coupons/{id}")
    Map<String,Object> update(@PathVariable String id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) { return service.save(id,body,jwt); }
    @DeleteMapping("/coupons/{id}")
    Map<String,Object> delete(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.delete(id,jwt); }
    @PostMapping("/coupons/validate") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> validate(@RequestBody Validate body) { return service.validate(body.code(),body.orderTotal()==null ? BigDecimal.ZERO : body.orderTotal()); }
}
