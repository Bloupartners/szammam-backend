package com.szammam.identity.service;

import com.szammam.identity.domain.OtpPurpose;

/**
 * Delivers a one-time code to a phone. {@link LoggingOtpSender} stands in for local
 * development only; production needs a real SMS gateway bean, without which the
 * application does not start.
 */
public interface OtpSender {

	void send(String phoneNumber, String code, OtpPurpose purpose);

}
