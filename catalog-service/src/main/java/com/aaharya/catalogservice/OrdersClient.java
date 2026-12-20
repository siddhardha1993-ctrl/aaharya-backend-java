package com.aaharya.catalogservice;
import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
@FeignClient(name="orders-service")
interface OrdersClient {
    @GetMapping("/internal/orders/{id}/review-context")
    Map<String,Object> reviewContext(@PathVariable("id") String id,@RequestHeader("X-Service-Token") String token);
}
