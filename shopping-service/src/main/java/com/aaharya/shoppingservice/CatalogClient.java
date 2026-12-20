package com.aaharya.shoppingservice;

import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name="catalog-service")
interface CatalogClient {
    @GetMapping("/internal/catalog/products/{id}")
    Map<String,Object> product(@PathVariable("id") String id,@RequestHeader("X-Service-Token") String token);
}
