package com.saga.camel.notification.infrastructure.observability;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/**
 * Acrescenta ao logger raiz um appender que exporta os logs por OTLP, ligado ao SDK
 * configurado pelo Spring Boot. Cada log sai com o traceId/spanId do span ativo e o orderId.
 *
 * <p>É feito por código, e não num logback-spring.xml, para manter a configuração de console
 * do Spring Boot (inclusive o formato estruturado de logging.structured.format.console).
 */
@Component
class OpenTelemetryAppenderInstaller implements InitializingBean {

    private final OpenTelemetry openTelemetry;

    OpenTelemetryAppenderInstaller(OpenTelemetry openTelemetry) {
        this.openTelemetry = openTelemetry;
    }

    @Override
    public void afterPropertiesSet() {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        Logger root = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        if (root.getAppender("OTEL") != null) {
            return;
        }
        OpenTelemetryAppender appender = new OpenTelemetryAppender();
        appender.setName("OTEL");
        appender.setContext(context);
        appender.setMdcAttributesIncluded("orderId");
        appender.setOpenTelemetry(openTelemetry);
        appender.start();
        root.addAppender(appender);
    }
}
