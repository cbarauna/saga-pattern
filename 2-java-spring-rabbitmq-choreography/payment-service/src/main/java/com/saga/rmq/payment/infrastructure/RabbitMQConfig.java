package com.saga.rmq.payment.infrastructure;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE_NAME = "saga.checkout.exchange";
    public static final String RISK_APPROVED_QUEUE = "payment.risk.approved.queue";

    @Bean
    public TopicExchange checkoutExchange() {
        return new TopicExchange(EXCHANGE_NAME, true, false);
    }

    @Bean
    public Queue riskApprovedQueue() {
        return QueueBuilder.durable(RISK_APPROVED_QUEUE).build();
    }

    @Bean
    public Binding riskApprovedBinding(Queue riskApprovedQueue, TopicExchange checkoutExchange) {
        return BindingBuilder.bind(riskApprovedQueue).to(checkoutExchange).with("risk.approved");
    }

    @Bean
    public Jackson2JsonMessageConverter jackson2JsonMessageConverter() {
        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter();
        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        typeMapper.setTypePrecedence(Jackson2JavaTypeMapper.TypePrecedence.INFERRED);
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }
}
