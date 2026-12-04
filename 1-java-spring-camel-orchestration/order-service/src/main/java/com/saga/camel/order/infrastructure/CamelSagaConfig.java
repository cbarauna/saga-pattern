package com.saga.camel.order.infrastructure;

import org.apache.camel.CamelContext;
import org.apache.camel.saga.InMemorySagaService;
import org.apache.camel.spring.boot.CamelContextConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CamelSagaConfig {

    @Bean
    public CamelContextConfiguration camelContextConfiguration() {
        return new CamelContextConfiguration() {
            @Override
            public void beforeApplicationStart(CamelContext camelContext) {
                try {
                    camelContext.addService(new InMemorySagaService());
                } catch (Exception e) {
                    throw new IllegalStateException("Failed to register InMemorySagaService", e);
                }
            }

            @Override
            public void afterApplicationStart(CamelContext camelContext) {
                // No-op
            }
        };
    }
}
