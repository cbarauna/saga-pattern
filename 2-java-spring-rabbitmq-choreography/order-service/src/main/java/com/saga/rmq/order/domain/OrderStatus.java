package com.saga.rmq.order.domain;

public enum OrderStatus {
    PENDING,
    AWAITING_RISK,
    CONFIRMED,
    CANCELLED
}
