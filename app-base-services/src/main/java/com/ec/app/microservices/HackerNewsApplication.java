package com.ec.app.microservices;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Application starter
 *
 * @author arobayo
 */
@SpringBootApplication(scanBasePackages = {"com.ec.app"})
public class HackerNewsApplication {

    public static void main(String[] args) {
        SpringApplication.run(HackerNewsApplication.class, args);
    }

}
