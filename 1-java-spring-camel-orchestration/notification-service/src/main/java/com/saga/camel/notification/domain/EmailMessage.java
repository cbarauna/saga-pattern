package com.saga.camel.notification.domain;

public record EmailMessage(String to, String subject, String body) {
}
