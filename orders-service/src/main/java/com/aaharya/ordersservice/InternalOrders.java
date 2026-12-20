package com.aaharya.ordersservice;

import com.aaharya.security.ServiceToken;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/internal/orders")
class InternalOrders {
    private final OrderStore store;
    private final String token;
    InternalOrders(OrderStore store,@Value("${app.service-token}") String token) { this.store=store; this.token=token; }
    @GetMapping("/analytics")
    List<Map<String,Object>> analytics(@RequestParam Instant from,@RequestParam Instant to,@RequestParam(required=false) String sellerId,
        @RequestHeader(value="X-Service-Token",required=false) String supplied) {
        ServiceToken.require(token,supplied);
        return store.analytics(from,to,sellerId);
    }
    @GetMapping("/analytics/prior-customers")
    List<String> priorCustomers(@RequestParam Instant before,@RequestHeader(value="X-Service-Token",required=false) String supplied) {
        ServiceToken.require(token,supplied);
        return store.customerIdsBefore(before);
    }
    @GetMapping("/{id}/payment-context")
    Map<String,Object> context(@PathVariable String id,@RequestHeader(value="X-Service-Token",required=false) String supplied) {
        ServiceToken.require(token,supplied);
        Order o=store.get(id);
        return Map.of("orderId",o.id,"customerId",o.customerId,"amount",o.totalAmount,"status",o.status,"state",o.sagaState);
    }
    @GetMapping("/{id}/review-context")
    Map<String,Object> review(@PathVariable String id,@RequestHeader(value="X-Service-Token",required=false) String supplied) {
        ServiceToken.require(token,supplied);
        return OrderStore.view(store.get(id));
    }
    @SuppressWarnings("unchecked")
    @PostMapping("/refund-update")
    Map<String,Object> refundUpdate(@RequestBody Map<String,Object> body,@RequestHeader(value="X-Service-Token",required=false) String supplied) {
        ServiceToken.require(token,supplied);
        String orderId=Objects.toString(body.get("orderId"),""); if(orderId.isBlank()) throw com.aaharya.security.ApiError.bad("orderId is required");
        boolean changed=store.cashfreeRefundUpdate(orderId,Objects.toString(body.get("refundId"),""),Objects.toString(body.get("cfRefundId"),""),
            Objects.toString(body.get("refundStatus"),""),body.get("details") instanceof Map<?,?> m?(Map<String,Object>)m:null,Boolean.TRUE.equals(body.get("markRefunded")));
        return Map.of("received",true,"orderId",orderId,"updated",changed);
    }
}
