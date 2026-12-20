package com.aaharya.ordersservice;

import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/orders")
class OrderController {
    private final OrderService service;
    OrderController(OrderService service) { this.service=service; }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> create(@Valid @RequestBody OrderRequests.Create dto,@AuthenticationPrincipal Jwt jwt,
        @RequestHeader(value="Idempotency-Key",required=false) String key) { return service.create(dto,jwt,key); }
    @GetMapping List<Map<String,Object>> all(@AuthenticationPrincipal Jwt jwt) { return service.list(null,null,jwt); }
    @GetMapping("/customer/{id}") List<Map<String,Object>> customer(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.list(id,null,jwt); }
    @GetMapping("/seller/{id}") List<Map<String,Object>> seller(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.list(null,id,jwt); }
    @GetMapping("/seller/{id}/search") Map<String,Object> sellerSearch(@PathVariable String id,@RequestParam Map<String,String> f,@AuthenticationPrincipal Jwt jwt) { return service.search(id,f,jwt); }
    @GetMapping("/search") Map<String,Object> search(@RequestParam Map<String,String> f,@AuthenticationPrincipal Jwt jwt) { return service.search(null,f,jwt); }
    @GetMapping("/{id}") Map<String,Object> one(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.one(id,jwt); }
    @GetMapping("/{id}/tracking") Map<String,Object> tracking(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.one(id,jwt); }
    @PutMapping("/{id}/status") Map<String,Object> status(@PathVariable String id,@Valid @RequestBody OrderRequests.Status dto,@AuthenticationPrincipal Jwt jwt) { return service.status(id,dto,jwt); }
    @PutMapping("/{id}/cancel") Map<String,Object> cancel(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.cancel(id,jwt,true); }
    @PutMapping("/{id}/approve-cancellation-refund") Map<String,Object> refund(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.refund(id,jwt); }
    @PutMapping("/{id}/return") Map<String,Object> requestReturn(@PathVariable String id,@Valid @RequestBody OrderRequests.Return dto,@AuthenticationPrincipal Jwt jwt) { return service.requestReturn(id,dto.returnReason(),jwt); }
}
