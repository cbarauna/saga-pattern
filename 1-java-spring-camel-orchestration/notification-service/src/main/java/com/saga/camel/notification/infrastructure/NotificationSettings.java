package com.saga.camel.notification.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.ZoneId;

@ConfigurationProperties("notification")
public record NotificationSettings(
        @DefaultValue("Saga Shop <pedidos@saga-shop.example>") String from,
        @DefaultValue("America/Sao_Paulo") ZoneId timeZone
) {
}
