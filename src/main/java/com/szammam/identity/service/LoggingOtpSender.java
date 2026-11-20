package com.szammam.identity.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.szammam.identity.domain.OtpPurpose;

import lombok.extern.slf4j.Slf4j;

/**
 * Development stand-in for an SMS gateway: writes the code to the log and sends nothing. Exists only with
 * {@code szammam.notifications.log-only=true} (set by the dev profile). Without it there is no {@link OtpSender}
 * and the application does not start until a real gateway is added.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "szammam.notifications.log-only", havingValue = "true")
public class LoggingOtpSender implements OtpSender {

    public LoggingOtpSender() {
        log.warn("szammam.notifications.log-only is on: SMS codes are written to the log and NOT sent");
    }

    @Override
    public void send(String phoneNumber, String code, OtpPurpose purpose) {
        log.info("[DEV] OTP for {} ({}): {}", phoneNumber, purpose, code);
    }
}
