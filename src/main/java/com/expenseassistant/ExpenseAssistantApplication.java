package com.expenseassistant;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

// Users come from the database, so Spring Boot must not create one with a random password
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class ExpenseAssistantApplication {

    public static void main(String[] args) {
        SpringApplication.run(ExpenseAssistantApplication.class, args);
    }
}
