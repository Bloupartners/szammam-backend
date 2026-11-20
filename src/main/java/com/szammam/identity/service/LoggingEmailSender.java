package com.szammam.identity.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * Development stand-in for an e-mail provider: writes the message (including confirmation links) to the log and
 * sends nothing. Exists only with {@code szammam.notifications.log-only=true} (set by the dev profile). Without it
 * there is no {@link EmailSender} and the application does not start until a real provider is added.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "szammam.notifications.log-only", havingValue = "true")
public class LoggingEmailSender implements EmailSender {

    public LoggingEmailSender() {
        log.warn("szammam.notifications.log-only is on: e-mails are written to the log and NOT sent");
    }

    @Override
    public void send(EmailMessage message) {
        log.info("[DEV] e-mail to {}: {}\n{}", message.to(), message.subject(), message.text());
    }
}
