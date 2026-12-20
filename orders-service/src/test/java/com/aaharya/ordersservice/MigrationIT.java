package com.aaharya.ordersservice;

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
    @Autowired OrderStore store;
    @Test void requestKeyIsIdempotent() {
        var total=new java.math.BigDecimal("100.00");
        var first=store.create("000000000000000000000001",null,"key","hash",total,new java.util.LinkedHashMap<>(),"placed");
        var second=store.create("000000000000000000000001",null,"key","hash",total,new java.util.LinkedHashMap<>(),"placed");
        assertEquals(first.id,second.id);
        assertThrows(ApiError.class,() -> store.create("000000000000000000000001",null,"key","different",total,new java.util.LinkedHashMap<>(),"placed"));
    }
}
