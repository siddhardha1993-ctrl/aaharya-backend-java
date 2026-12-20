package com.aaharya.paymentsservice;

import com.aaharya.security.ApiError;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "eureka.client.enabled=false","spring.cloud.discovery.enabled=false","spring.rabbitmq.listener.simple.auto-startup=false",
    "app.jwt-secret=integration-test-secret-with-at-least-32-bytes",
    "app.service-token=integration-test-service-token-with-at-least-32-bytes","app.auth-mock=true",
    "app.cashfree.app-id=","app.cashfree.secret=","app.cashfree.env=sandbox","app.cashfree.notify-url=","app.cashfree.return-url=",
    "app.billing-home-state=Telangana","app.google-client-id=","app.firebase-project-id=",
    "app.msg91.auth-key=","app.msg91.number=","app.msg91.template="
})
class MigrationIT {
    @Container static final PostgreSQLContainer POSTGRES=new PostgreSQLContainer("postgres:17-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username",POSTGRES::getUsername);
        r.add("spring.datasource.password",POSTGRES::getPassword);
    }
    @Autowired PaymentStore store;
    @Autowired org.springframework.jdbc.core.JdbcTemplate db;
    @Test void duplicateSuccessProducesOneEvent() {
        var amount=new java.math.BigDecimal("100.00");
        store.begin("gateway-test","000000000000000000000001","000000000000000000000002",null,amount,"Test","9876543210","test@example.com");
        store.complete("gateway-test","payment-test",amount,Map.of("status","PAID"));
        store.complete("gateway-test","payment-test",amount,Map.of("status","PAID"));
        assertEquals(1,db.queryForObject("select count(*) from outbox_events where routing_key='payment.completed'",Integer.class));
    }
}
