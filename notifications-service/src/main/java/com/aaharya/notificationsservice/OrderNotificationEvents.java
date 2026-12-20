package com.aaharya.notificationsservice;
import java.util.*;
import org.springframework.amqp.core.*;
import org.springframework.amqp.core.Queue;
import org.springframework.context.annotation.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import tools.jackson.databind.ObjectMapper;
@Configuration
class NotificationMessagingConfiguration {
    @Bean Queue notificationQueue() { return QueueBuilder.durable("notifications.orders").deadLetterExchange("aaharya.dead").deadLetterRoutingKey("notifications.orders").build(); }
    @Bean DirectExchange notificationDeadExchange() { return new DirectExchange("aaharya.dead",true,false); }
    @Bean Queue notificationDeadQueue() { return new Queue("notifications.orders.dlq"); }
    @Bean Binding notificationDeadBinding(Queue notificationDeadQueue,DirectExchange notificationDeadExchange) {
        return BindingBuilder.bind(notificationDeadQueue).to(notificationDeadExchange).with("notifications.orders");
    }
    @Bean Queue requestedQueue() { return QueueBuilder.durable("notifications.requested").deadLetterExchange("aaharya.dead").deadLetterRoutingKey("notifications.orders").build(); }
    @Bean Binding requestedBinding(Queue requestedQueue,TopicExchange eventsExchange) {
        return BindingBuilder.bind(requestedQueue).to(eventsExchange).with("notification.requested");
    }
    @Bean Binding notificationOrderBinding(Queue notificationQueue,TopicExchange eventsExchange) {
        return BindingBuilder.bind(notificationQueue).to(eventsExchange).with("order.status.updated");
    }
}
@org.springframework.stereotype.Component
class OrderNotificationEvents {
    private final NotificationService service;
    private final ObjectMapper json;
    OrderNotificationEvents(NotificationService service,ObjectMapper json) { this.service=service; this.json=json; }
    @RabbitListener(queues="notifications.orders")
    void receive(String body) {
        Map<?,?> event=json.readValue(body,Map.class);
        if (!"order.status.updated".equals(event.get("type")) || !"1".equals(String.valueOf(event.get("version"))))
            throw new IllegalArgumentException("Unsupported event");
        if (!(event.get("payload") instanceof Map<?,?> p)) throw new IllegalArgumentException("Missing payload");
        String status=Objects.toString(p.get("status"),"");
        String[] copy=switch(status) {
            case "confirmed" -> new String[]{"order_accepted","Order accepted","Your order has been accepted and is being packed."};
            case "packed" -> new String[]{"order_status","Order packed","Your order is packed and ready to ship."};
            case "shipped" -> new String[]{"order_status","Order shipped","Your order is on the way."};
            case "out_for_delivery" -> new String[]{"order_status","Out for delivery","Your order is out for delivery today."};
            case "delivered" -> new String[]{"order_status","Order delivered","Your order has been delivered. Enjoy your purchase!"};
            case "cancelled" -> new String[]{"order_status","Order cancelled","Your order was cancelled."};
            default -> null;
        };
        if (copy==null) return;
        String order=Objects.toString(p.get("orderId"),"");
        service.create(Objects.toString(event.get("eventId")),Objects.toString(p.get("customerId")),copy[1],copy[2],copy[0],order,null,
            Map.of("type",copy[0],"orderId",order,"status",status,"route","/order-tracking/"+order));
    }
    @RabbitListener(queues="notifications.requested")
    void requested(String body) {
        Map<?,?> event=json.readValue(body,Map.class);
        if (!"notification.requested".equals(event.get("type")) || !"1".equals(String.valueOf(event.get("version"))))
            throw new IllegalArgumentException("Unsupported event");
        Map<?,?> p=(Map<?,?>)event.get("payload");
        @SuppressWarnings("unchecked") Map<String,String> data=(Map<String,String>)p.get("data");
        service.create(Objects.toString(event.get("eventId")),Objects.toString(p.get("userId")),
            Objects.toString(p.get("title")),Objects.toString(p.get("body")),Objects.toString(p.get("type")),null,null,data);
    }
}
