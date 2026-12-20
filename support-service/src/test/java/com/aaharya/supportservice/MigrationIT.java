package com.aaharya.supportservice;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
@Testcontainers @SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.MOCK,properties={
 "eureka.client.enabled=false","spring.cloud.discovery.enabled=false","spring.rabbitmq.listener.simple.auto-startup=false",
 "app.jwt-secret=integration-test-secret-with-at-least-32-bytes","app.service-token=integration-test-service-token-with-at-least-32-bytes",
 "app.chatbot-url=","app.chatbot-token="
})
class MigrationIT {
 @Container static final PostgreSQLContainer POSTGRES=new PostgreSQLContainer("postgres:17-alpine");
 @DynamicPropertySource static void database(DynamicPropertyRegistry r) {
  r.add("spring.datasource.url",POSTGRES::getJdbcUrl); r.add("spring.datasource.username",POSTGRES::getUsername); r.add("spring.datasource.password",POSTGRES::getPassword);
 }
 @Autowired JdbcTemplate db;
 @Autowired SupportService service;
 @MockitoBean IdentityClient identity;
 @Test void ticketDataIsPersistedAndPrivateActivityIsFiltered() {
  String ticket="000000000000000000000001",user="000000000000000000000002";
  var data=new LinkedHashMap<String,Object>();
  data.put("subject","Delivery question"); data.put("description","Can you please check my delivery?");
  data.put("messages",List.of(Map.of("body","Private note","internal",true),Map.of("body","Public update","internal",false)));
  data.put("activity",List.of(Map.of("details","Private action","customerVisible",false),Map.of("details","Public action","customerVisible",true)));
  db.update("insert into support_tickets(id,reference,customer_id,status,category,priority,data) values (?,?,?,?,?,?,cast(? as jsonb))",
   ticket,"VM-20261216-ABCDEF01",user,"OPEN","DELIVERY","MEDIUM",new tools.jackson.databind.ObjectMapper().writeValueAsString(data));
  var jwt=org.springframework.security.oauth2.jwt.Jwt.withTokenValue("test").header("alg","HS256").subject(user).claim("role","customer").build();
  var visible=service.get(ticket,jwt,false);
  assertEquals(1,((List<?>)visible.get("messages")).size());
  assertEquals(1,((List<?>)visible.get("activity")).size());
  assertThrows(com.aaharya.security.ApiError.class,()->service.get(ticket,
    org.springframework.security.oauth2.jwt.Jwt.withTokenValue("test").header("alg","HS256").subject("000000000000000000000003").claim("role","customer").build(),false));
 }
 @Test void unavailableAiCreatesHumanTicketSafely() {
  String user="000000000000000000000009";
  var jwt=org.springframework.security.oauth2.jwt.Jwt.withTokenValue("test").header("alg","HS256").subject(user).claim("role","customer").build();
  org.mockito.Mockito.when(identity.user(org.mockito.ArgumentMatchers.eq(user),org.mockito.ArgumentMatchers.anyString()))
   .thenReturn(Map.of("id",user,"name","Customer","role","customer","active",true));
  org.mockito.Mockito.when(identity.team(org.mockito.ArgumentMatchers.anyString())).thenReturn(List.of());
  var ticket=service.create(new SupportService.Create("Where is my order?","I would like help with the tracking status.","DELIVERY",null,null),jwt);
  assertEquals("OPEN",ticket.get("status"));
  assertEquals("HUMAN_REQUIRED",ticket.get("resolutionType"));
  assertEquals(false,ticket.get("aiResolved"));
 }
}
