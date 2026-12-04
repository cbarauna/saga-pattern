package com.saga.rmq.order.infrastructure;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE_NAME = "saga.checkout.exchange";
    public static final String ORDER_COMPLETED_QUEUE = "order.payment.completed.queue";
    public static final String ORDER_FAILED_QUEUE = "order.saga.failed.queue";
    public static final String ORDER_RISK_PENDING_QUEUE = "order.risk.pending.queue";

    @Bean
    public TopicExchange checkoutExchange() {
        return new TopicExchange(EXCHANGE_NAME, true, false);
    }

    @Bean
    public Queue orderCompletedQueue() {
        return QueueBuilder.durable(ORDER_COMPLETED_QUEUE).build();
    }

    @Bean
    public Queue orderFailedQueue() {
        return QueueBuilder.durable(ORDER_FAILED_QUEUE).build();
    }

    @Bean
    public Queue orderRiskPendingQueue() {
        return QueueBuilder.durable(ORDER_RISK_PENDING_QUEUE).build();
    }

    @Bean
    public Binding orderCompletedBinding(Queue orderCompletedQueue, TopicExchange checkoutExchange) {
        return BindingBuilder.bind(orderCompletedQueue).to(checkoutExchange).with("payment.completed");
    }

    @Bean
    public Binding orderPaymentFailedBinding(Queue orderFailedQueue, TopicExchange checkoutExchange) {
        return BindingBuilder.bind(orderFailedQueue).to(checkoutExchange).with("payment.failed");
    }

    @Bean
    public Binding orderInventoryFailedBinding(Queue orderFailedQueue, TopicExchange checkoutExchange) {
        return BindingBuilder.bind(orderFailedQueue).to(checkoutExchange).with("inventory.failed");
    }

    @Bean
    public Binding orderRiskRejectedBinding(Queue orderFailedQueue, TopicExchange checkoutExchange) {
        return BindingBuilder.bind(orderFailedQueue).to(checkoutExchange).with("risk.rejected");
    }

    @Bean
    public Binding orderRiskPendingBinding(Queue orderRiskPendingQueue, TopicExchange checkoutExchange) {
        return BindingBuilder.bind(orderRiskPendingQueue).to(checkoutExchange).with("risk.pending");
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
