package com.aaharya.assistanceservice;

import java.util.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name="catalog-service")
interface CatalogClient {
    @GetMapping("/products")
    List<Map<String,Object>> search(@RequestParam Map<String,String> filters);
    @GetMapping("/products/{id}")
    Map<String,Object> product(@PathVariable("id") String id);
}
@FeignClient(name="orders-service")
interface OrdersClient {
    @GetMapping("/orders/customer/{customerId}")
    List<Map<String,Object>> customerOrders(@PathVariable("customerId") String user,
        @RequestHeader("Authorization") String authorization);
    @GetMapping("/orders/{id}")
    Map<String,Object> customerOrder(@PathVariable("id") String id,
        @RequestHeader("Authorization") String authorization);
}
@FeignClient(name="shopping-service")
interface ShoppingClient {
    @GetMapping("/wishlist")
    Map<String,Object> wishlist(@RequestHeader("Authorization") String authorization);
    @GetMapping("/coupons")
    List<Map<String,Object>> coupons();
    @PostMapping("/coupons/validate")
    Map<String,Object> validateCoupon(@RequestBody Map<String,Object> body);
}
