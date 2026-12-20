package com.aaharya.supportservice;
import java.util.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
@FeignClient(name="identity-service")
interface IdentityClient {
 @GetMapping("/internal/identity/users/{id}/authorization")
 Map<String,Object> user(@PathVariable("id") String id,@RequestHeader("X-Service-Token") String token);
 @GetMapping("/internal/identity/support-team")
 List<Map<String,Object>> team(@RequestHeader("X-Service-Token") String token);
}
@FeignClient(name="orders-service")
interface OrderClient {
 @GetMapping("/internal/orders/{id}/review-context")
 Map<String,Object> order(@PathVariable("id") String id,@RequestHeader("X-Service-Token") String token);
}
@FeignClient(name="catalog-service")
interface CatalogClient {
 @GetMapping("/internal/catalog/products/{id}")
 Map<String,Object> product(@PathVariable("id") String id,@RequestHeader("X-Service-Token") String token);
}
