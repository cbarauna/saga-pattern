package com.saga.rmq.inventory.infrastructure;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE_NAME = "saga.checkout.exchange";
    public static final String ORDER_CREATED_QUEUE = "inventory.order.created.queue";
    public static final String PAYMENT_FAILED_QUEUE = "inventory.payment.failed.queue";

    @Bean
    public TopicExchange checkoutExchange() {
        return new TopicExchange(EXCHANGE_NAME, true, false);
    }

    @Bean
    public Queue orderCreatedQueue() {
        return QueueBuilder.durable(ORDER_CREATED_QUEUE).build();
    }

    @Bean
    public Queue paymentFailedQueue() {
        return QueueBuilder.durable(PAYMENT_FAILED_QUEUE).build();
    }

    @Bean
    public Binding orderCreatedBinding(Queue orderCreatedQueue, TopicExchange checkoutExchange) {
        return BindingBuilder.bind(orderCreatedQueue).to(checkoutExchange).with("order.created");
    }

    @Bean
    public Binding paymentFailedBinding(Queue paymentFailedQueue, TopicExchange checkoutExchange) {
        return BindingBuilder.bind(paymentFailedQueue).to(checkoutExchange).with("payment.failed");
    }

    @Bean
    public Binding riskRejectedBinding(Queue paymentFailedQueue, TopicExchange checkoutExchange) {
        return BindingBuilder.bind(paymentFailedQueue).to(checkoutExchange).with("risk.rejected");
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
