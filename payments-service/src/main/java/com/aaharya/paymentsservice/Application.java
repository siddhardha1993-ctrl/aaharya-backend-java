package com.aaharya.paymentsservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Import;
import com.aaharya.messaging.MessagingConfig;

@SpringBootApplication @EnableFeignClients @Import(MessagingConfig.class)
public class Application {
    public static void main(String[] args) { SpringApplication.run(Application.class,args); }
}
