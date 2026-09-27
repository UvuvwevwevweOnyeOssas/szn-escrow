package com.szn.escrow;

import com.szn.escrow.module.auth.service.AuthService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class SznEscrowApplication {

    public static void main(String[] args) {
        SpringApplication.run(SznEscrowApplication.class, args);
    }

    @Bean
    public ApplicationRunner initAdminUser(
            AuthService authService,
            @Value("${app.admin.username:admin}") String adminUsername,
            @Value("${app.admin.email:admin@sznescrow.com}") String adminEmail,
            @Value("${app.admin.phone:09000000000}") String adminPhone,
            @Value("${app.admin.password:AdminSecret123!}") String adminPassword) {

        return args -> authService.createAdminIfNotExists(adminUsername, adminEmail, adminPhone, adminPassword);
    }

}
