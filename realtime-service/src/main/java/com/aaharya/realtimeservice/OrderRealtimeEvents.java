package com.aaharya.realtimeservice;

import com.corundumstudio.socketio.SocketIOServer;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;

@Configuration
class RealtimeQueueConfiguration {
    @Bean TopicExchange realtimeEventsExchange() { return new TopicExchange("aaharya.events",true,false); }
    @Bean Queue realtimeOrdersQueue() {
        return QueueBuilder.durable("realtime.orders").deadLetterExchange("aaharya.dead")
            .deadLetterRoutingKey("realtime.orders").build();
    }
    @Bean DirectExchange realtimeDeadExchange() { return new DirectExchange("aaharya.dead",true,false); }
    @Bean Queue realtimeOrdersDeadQueue() { return new Queue("realtime.orders.dlq"); }
    @Bean Binding realtimeDeadBinding(Queue realtimeOrdersDeadQueue,DirectExchange realtimeDeadExchange) {
        return BindingBuilder.bind(realtimeOrdersDeadQueue).to(realtimeDeadExchange).with("realtime.orders");
    }
    @Bean Binding realtimeOrdersBinding(Queue realtimeOrdersQueue,TopicExchange eventsExchange) {
        return BindingBuilder.bind(realtimeOrdersQueue).to(eventsExchange).with("order.#");
    }
}

@Component
class OrderRealtimeEvents {
    private final OrderEventBroadcaster broadcaster;
    private final ObjectMapper json;
    OrderRealtimeEvents(OrderEventBroadcaster broadcaster,ObjectMapper json) { this.broadcaster=broadcaster; this.json=json; }

    @RabbitListener(queues="realtime.orders")
    void receive(String body) {
        Map<?,?> event;
        try { event=json.readValue(body,Map.class); }
        catch (IOException e) { throw new IllegalArgumentException("Malformed order event",e); }
        if (!(event.get("type") instanceof String type) || !type.startsWith("order."))
            throw new IllegalArgumentException("Unsupported order event");
        if (!(event.get("payload") instanceof Map<?,?> p)) throw new IllegalArgumentException("Missing order event payload");
        String orderId=Objects.toString(p.get("orderId"),"");
        String status=Objects.toString(p.get("status"),"");
        if (orderId.isBlank() || status.isBlank()) return;
        var update=new LinkedHashMap<String,Object>();
        update.put("orderId",orderId);
        update.put("status",status);
        update.put("timestamp",Objects.toString(event.get("occurredAt"),Instant.now().toString()));
        broadcaster.statusUpdate(update);
        if ("order.created".equals(type)) {
            Object rawOrder=p.get("newOrder");
            if (rawOrder instanceof Map<?,?> newOrder) {
                String sellerId=Objects.toString(p.get("sellerId"),"");
                broadcaster.newOrder(sellerId,newOrder);
            }
        }
    }
}

interface OrderEventBroadcaster {
    void statusUpdate(Map<String,Object> event);
    void newOrder(String sellerId,Map<?,?> order);
}

@Component
class SocketOrderEventBroadcaster implements OrderEventBroadcaster {
    private final SocketIOServer socket;
    SocketOrderEventBroadcaster(SocketIOServer socket) { this.socket=socket; }
    @Override public void statusUpdate(Map<String,Object> event) {
        socket.getBroadcastOperations().sendEvent("orderStatusUpdate",event);
    }
    @Override public void newOrder(String sellerId,Map<?,?> order) {
        if (sellerId==null || sellerId.isBlank()) socket.getBroadcastOperations().sendEvent("newOrder",order);
        else socket.getRoomOperations("seller_"+sellerId).sendEvent("newOrder",order);
    }
}
