package com.saga.camel.inventory.domain;

public record Reservation(String orderId, String productId, int quantity, ReservationStatus status) {
}
