package com.aaharya.notificationsservice;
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
@Testcontainers @SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.MOCK,properties={
 "eureka.client.enabled=false","spring.cloud.discovery.enabled=false","spring.rabbitmq.listener.simple.auto-startup=false",
 "app.jwt-secret=integration-test-secret-with-at-least-32-bytes","app.service-token=integration-test-service-token-with-at-least-32-bytes"
})
class MigrationIT {
 @Container static final PostgreSQLContainer POSTGRES=new PostgreSQLContainer("postgres:17-alpine");
 @DynamicPropertySource static void database(DynamicPropertyRegistry r) {
  r.add("spring.datasource.url",POSTGRES::getJdbcUrl); r.add("spring.datasource.username",POSTGRES::getUsername); r.add("spring.datasource.password",POSTGRES::getPassword);
 }
 @Autowired NotificationService service;
 @Test void tokensAndNotificationsAreScopedAndEventsAreIdempotent() {
  String user="000000000000000000000001";
  service.token(user,"a".repeat(24),false);
  service.create("event-1",user,"Order shipped","On the way","order_status","000000000000000000000002",null,
    Map.of("orderId","000000000000000000000002"));
  service.create("event-1",user,"Order shipped","On the way","order_status","000000000000000000000002",null,
    Map.of("orderId","000000000000000000000002"));
  assertEquals(1,service.list(user).size());
  assertEquals(1L,service.count(user).get("count"));
  var result=service.list(user).getFirst();
  service.read(user,result.get("_id").toString());
  assertEquals(0L,service.count(user).get("count"));
 }
}
