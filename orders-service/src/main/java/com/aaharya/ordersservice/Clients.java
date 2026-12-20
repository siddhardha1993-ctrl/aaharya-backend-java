package com.aaharya.ordersservice;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name="catalog-service")
interface CatalogClient {
    @GetMapping("/internal/catalog/products/{id}") Map<String,Object> product(@PathVariable("id") String id,@RequestHeader("X-Service-Token") String token);
    @PostMapping("/internal/catalog/reservations/{id}") Map<String,Object> reserve(@PathVariable("id") String id,@RequestBody List<Map<String,Object>> items,@RequestHeader("X-Service-Token") String token);
    @PostMapping("/internal/catalog/reservations/{id}/{state}") Map<String,Object> transition(@PathVariable("id") String id,@PathVariable("state") String state,@RequestHeader("X-Service-Token") String token);
    @PostMapping("/internal/catalog/returns/{id}/stock") Map<String,Object> restoreReturn(@PathVariable("id") String id,@RequestBody List<Map<String,Object>> items,@RequestHeader("X-Service-Token") String token);
    @GetMapping("/internal/catalog/analytics") Map<String,Object> analytics(@RequestParam(value="sellerId",required=false) String sellerId,@RequestHeader("X-Service-Token") String token);
}
@FeignClient(name="shopping-service")
interface ShoppingClient {
    record Redemption(String code,BigDecimal total,boolean reverse) {}
    @PostMapping("/internal/shopping/validate") Map<String,Object> validate(@RequestBody Redemption body,@RequestHeader("X-Service-Token") String token);
    @PostMapping("/internal/shopping/redemptions/{id}") Map<String,Object> redeem(@PathVariable("id") String id,@RequestBody Redemption body,@RequestHeader("X-Service-Token") String token);
}
@FeignClient(name="payments-service")
interface PaymentClient {
    @GetMapping("/internal/payments/config") Map<String,Object> config(@RequestHeader("X-Service-Token") String token);
    @PostMapping("/internal/payments/refund") Map<String,Object> refund(@RequestBody Map<String,Object> body,@RequestHeader("X-Service-Token") String token);
}
@FeignClient(name="identity-service")
interface IdentityClient {
    @GetMapping("/internal/identity/users/{id}/seller") Map<String,Object> seller(@PathVariable("id") String id,@RequestHeader("X-Service-Token") String token);
    @GetMapping("/internal/identity/users/{id}/authorization") Map<String,Object> authorization(@PathVariable("id") String id,@RequestHeader("X-Service-Token") String token);
}
