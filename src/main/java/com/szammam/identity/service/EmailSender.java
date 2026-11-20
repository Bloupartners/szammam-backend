package com.szammam.identity.service;

/** Delivers an e-mail. {@link LoggingEmailSender} is the development stand-in; replace it with SMTP or a provider. */
public interface EmailSender {

    void send(EmailMessage message);

    record EmailMessage(String to, String subject, String text) {
    }
}
