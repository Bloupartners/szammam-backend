package com.szammam.identity.service;

/**
 * Delivers an e-mail. {@link LoggingEmailSender} stands in for local development only; production needs a real
 * e-mail provider bean, without which the application does not start.
 */
public interface EmailSender {

    void send(EmailMessage message);

    record EmailMessage(String to, String subject, String text) {
    }
}
