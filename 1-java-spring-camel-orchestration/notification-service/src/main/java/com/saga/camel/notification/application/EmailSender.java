package com.saga.camel.notification.application;

import com.saga.camel.notification.domain.EmailMessage;

public interface EmailSender {

    void send(EmailMessage message);
}
