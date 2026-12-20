package com.aaharya.realtimeservice;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OrderRealtimeEventsTest {
    static class Capture implements OrderEventBroadcaster {
        final List<Map<String,Object>> statuses=new ArrayList<>();
        final List<String> sellers=new ArrayList<>();
        final List<Map<?,?>> newOrders=new ArrayList<>();
        @Override public void statusUpdate(Map<String,Object> event) { statuses.add(event); }
        @Override public void newOrder(String sellerId,Map<?,?> order) { sellers.add(sellerId); newOrders.add(order); }
    }

    @Test
    void forwardsStatusWithTheExistingSocketIoEventFields() {
        var capture=new Capture();
        var listener=new OrderRealtimeEvents(capture,new ObjectMapper());
        listener.receive("""
            {"type":"order.status.updated","occurredAt":"2026-12-16T01:02:03Z","payload":{"orderId":"0123456789abcdef01234567","customerId":"fedcba9876543210fedcba98","status":"shipped"}}
            """);
        assertEquals(1,capture.statuses.size());
        assertEquals("0123456789abcdef01234567",capture.statuses.getFirst().get("orderId"));
        assertEquals("shipped",capture.statuses.getFirst().get("status"));
        assertEquals("2026-12-16T01:02:03Z",capture.statuses.getFirst().get("timestamp"));
    }

    @Test
    void publishesSellerNewOrderAndStatusForCreatedOrder() {
        var capture=new Capture();
        var listener=new OrderRealtimeEvents(capture,new ObjectMapper());
        listener.receive("""
            {"type":"order.created","occurredAt":"2026-12-16T01:02:03Z","payload":{"orderId":"0123456789abcdef01234567","customerId":"fedcba9876543210fedcba98","sellerId":"aaaaaaaaaaaaaaaaaaaaaaaa","status":"placed","newOrder":{"_id":"0123456789abcdef01234567","totalAmount":1200,"items":[]}}}
            """);
        assertEquals("placed",capture.statuses.getFirst().get("status"));
        assertEquals("aaaaaaaaaaaaaaaaaaaaaaaa",capture.sellers.getFirst());
        assertEquals("0123456789abcdef01234567",capture.newOrders.getFirst().get("_id"));
    }
}
