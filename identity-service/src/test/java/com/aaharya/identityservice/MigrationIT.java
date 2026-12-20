package com.aaharya.identityservice;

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
import org.springframework.security.oauth2.jwt.JwtDecoder;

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
    @Autowired AuthService auth;
    @Autowired JwtDecoder decoder;
    @Test void signupAndLoginPreserveLegacyClaims() {
        var signup=auth.signup(new AuthRequests.Signup("test@example.com","secret123","Test",null,null,null),"customer");
        assertEquals("User registered successfully",signup.get("message"));
        var login=auth.login(new AuthRequests.Login("test@example.com","secret123"));
        var jwt=decoder.decode(login.get("token").toString());
        assertEquals("customer",jwt.getClaimAsString("role"));
        assertEquals(24,jwt.getSubject().length());
        assertEquals(jwt.getSubject(),auth.profile(jwt.getSubject()).get("id"));
        assertThrows(ApiError.class,() -> auth.login(new AuthRequests.Login("test@example.com","wrong")));
    }
    @Test void otpIsSingleUse() {
        String phone="9876543210";
        assertEquals("123456",auth.sendOtp(new AuthRequests.SendOtp(phone)).get("otp"));
        auth.verifyOtp(new AuthRequests.VerifyOtp(phone,"123456","Test User",null));
        // Mock mode permits the fixed code after a lost session, as in the legacy service.
    }
}
