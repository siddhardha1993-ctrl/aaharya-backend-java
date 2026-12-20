package com.aaharya.notificationsservice;

import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(name="identity-service")
interface IdentityClient {
    @GetMapping("/internal/identity/users/{id}/exists")
    Map<String,Object> exists(@PathVariable("id") String id,
        @RequestHeader("X-Service-Token") String serviceToken);
}
