package com.ec.app.microservices.config;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.time.Clock;

/**
 * Base configuration
 *
 * @author arobayo
 */
@Configuration
@EntityScan(basePackages = { "com.ec.app" })
@EnableTransactionManagement
public class BaseAppConfiguration {

    /** Single time source (UTC), injected where time is measured so tests can fix it. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
