package com.saga.camel.notification.infrastructure;

import com.saga.camel.notification.application.NotificationRepository;
import com.saga.camel.notification.application.NotificationRepository.Notification;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/notifications")
@Tag(name = "Notifications", description = "Notifications sent for an order")
class NotificationController {

    private final NotificationRepository repository;

    NotificationController(NotificationRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/{orderId}")
    @Operation(summary = "List an order's notifications", description = "SENT, SKIPPED (no customer e-mail) or SENDING.")
    List<Notification> byOrder(@PathVariable String orderId) {
        return repository.findByOrderId(orderId);
    }
}
