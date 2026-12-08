package com.saga.camel.order.infrastructure;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

@Configuration
@EnableScheduling
class OrderConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
