package com.aaharya.paymentsservice;

import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name="orders-service")
interface OrderClient {
    @GetMapping("/internal/orders/{id}/payment-context")
    Map<String,Object> context(@PathVariable("id") String id,@RequestHeader("X-Service-Token") String token);
    @PostMapping("/internal/orders/refund-update") Map<String,Object> refundUpdate(@RequestBody Map<String,Object> body,@RequestHeader("X-Service-Token") String token);
}
