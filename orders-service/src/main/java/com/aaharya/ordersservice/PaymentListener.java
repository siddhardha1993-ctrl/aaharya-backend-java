package com.aaharya.ordersservice;

import java.math.BigDecimal;
import java.util.Map;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class PaymentListener {
    private final ObjectMapper json;
    private final OrderStore store;
    private final OrderWorkflow workflow;
    PaymentListener(ObjectMapper json,OrderStore store,OrderWorkflow workflow) { this.json=json; this.store=store; this.workflow=workflow; }
    @RabbitListener(queues="orders.payment")
    void receive(String body) {
        Map<?,?> event=json.readValue(body,Map.class);
        if (!"payment.completed".equals(event.get("type")) || !"1".equals(String.valueOf(event.get("version"))))
            throw new IllegalArgumentException("Unsupported payment event");
        Map<?,?> p=(Map<?,?>)event.get("payload");
        String order=p.get("orderId").toString();
        store.payment(order,p.get("gatewayId").toString(),p.get("paymentId").toString(),
            new BigDecimal(p.get("amount").toString()),event.get("eventId").toString());
        workflow.run(order);
    }
}
