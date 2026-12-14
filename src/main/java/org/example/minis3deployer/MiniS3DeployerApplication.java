package org.example.minis3deployer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

// Accounts live in our own users table; without the exclusion Spring Boot also creates a default "user" login.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class MiniS3DeployerApplication {

    public static void main(String[] args) {
        SpringApplication.run(MiniS3DeployerApplication.class, args);
    }

}
