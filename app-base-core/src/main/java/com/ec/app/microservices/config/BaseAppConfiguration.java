package com.ec.app.microservices.config;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * Base configuration
 *
 * @author arobayo
 */
@Configuration
@EntityScan(basePackages = { "com.ec.app" })
@EnableTransactionManagement
public class BaseAppConfiguration {
}
