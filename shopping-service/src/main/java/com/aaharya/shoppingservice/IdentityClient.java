package com.aaharya.shoppingservice;

import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name="identity-service")
interface IdentityClient {
    @GetMapping("/internal/identity/users/{id}/authorization")
    Map<String,Object> authorization(@PathVariable("id") String id, @RequestHeader("X-Service-Token") String token);
    @GetMapping("/internal/identity/users/{id}/seller")
    Map<String,Object> seller(@PathVariable("id") String id, @RequestHeader("X-Service-Token") String token);
}
