package com.aaharya.ordersservice;

import java.math.BigDecimal;
import java.util.Map;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.core.*;
import org.springframework.context.annotation.*;
import tools.jackson.databind.ObjectMapper;

@Configuration
class PaymentEvents {
    @Bean Queue orderPaymentsQueue() {
        return QueueBuilder.durable("orders.payment").deadLetterExchange("aaharya.dead").deadLetterRoutingKey("orders.payment").build();
    }
    @Bean DirectExchange deadExchange() { return new DirectExchange("aaharya.dead",true,false); }
    @Bean Queue orderPaymentsDead() { return QueueBuilder.durable("orders.payment.dlq").build(); }
    @Bean Binding deadBinding(Queue orderPaymentsDead,DirectExchange deadExchange) { return BindingBuilder.bind(orderPaymentsDead).to(deadExchange).with("orders.payment"); }
    @Bean Binding paymentBinding(Queue orderPaymentsQueue,TopicExchange eventsExchange) { return BindingBuilder.bind(orderPaymentsQueue).to(eventsExchange).with("payment.completed"); }
}
