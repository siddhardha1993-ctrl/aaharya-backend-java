package com.aaharya.platformservice;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;
import com.aaharya.messaging.MessagingConfig;
@SpringBootApplication @org.springframework.cloud.openfeign.EnableFeignClients @Import(MessagingConfig.class)
public class Application {
 public static void main(String[] args) { SpringApplication.run(Application.class,args); }
}
