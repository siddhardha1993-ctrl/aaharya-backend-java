package com.aaharya.messaging;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration @EnableScheduling @Import({Outbox.class,OutboxPublisher.class})
public class MessagingConfig {
    @Bean TopicExchange eventsExchange() { return new TopicExchange("aaharya.events",true,false); }
}
