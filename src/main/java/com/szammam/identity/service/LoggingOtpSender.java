package com.szammam.identity.service;

import org.springframework.stereotype.Component;

import com.szammam.identity.domain.OtpPurpose;

import lombok.extern.slf4j.Slf4j;

/** Development stand-in for an SMS gateway: writes the code to the log. Not for production. */
@Slf4j
@Component
public class LoggingOtpSender implements OtpSender {

    @Override
    public void send(String phoneNumber, String code, OtpPurpose purpose) {
        log.info("[DEV] OTP for {} ({}): {}", phoneNumber, purpose, code);
    }
}
