package com.szammam.identity.service;

import com.szammam.identity.domain.OtpPurpose;

/** Delivers a one-time code to a phone. Replace {@link LoggingOtpSender} with a real SMS gateway. */
public interface OtpSender {

    void send(String phoneNumber, String code, OtpPurpose purpose);
}
