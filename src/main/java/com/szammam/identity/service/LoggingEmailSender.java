package com.szammam.identity.service;

import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/** Development stand-in for an e-mail provider: writes the message to the log. Not for production. */
@Slf4j
@Component
public class LoggingEmailSender implements EmailSender {

    @Override
    public void send(EmailMessage message) {
        log.info("[DEV] e-mail to {}: {}\n{}", message.to(), message.subject(), message.text());
    }
}
