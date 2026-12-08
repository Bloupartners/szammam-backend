package com.szammam.identity.service;

import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.User;
import com.szammam.identity.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phone and e-mail rules every way of changing a user shares (admin edits, own account,
 * confirmed profile changes): unique among live users, and a new phone is unverified.
 * Transactional like its callers, so a failed check marks their transaction as before.
 */
@Service
@RequiredArgsConstructor
@Transactional
class UserFieldRules {

	private final UserRepository userRepository;

	void changePhoneUnverified(User user, String phoneNumber) {
		String phone = PhoneNumbers.normalize(phoneNumber);
		if (!phone.equals(user.getPhoneNumber())) {
			requirePhoneFree(phone);
			user.setPhoneNumber(phone);
			user.setPhoneVerifiedAt(null);
		}
	}

	void changeEmail(User user, String email) {
		String value = UserService.blankToNull(email);
		if (value != null && !value.equalsIgnoreCase(user.getEmail())) {
			requireEmailFree(value);
		}
		user.setEmail(value);
	}

	void requirePhoneFree(String phone) {
		if (userRepository.existsByPhoneNumber(phone)) {
			throw ApiException.conflict("phone_taken", "Phone number is already registered");
		}
	}

	boolean isEmailTaken(String email) {
		return userRepository.existsByEmailIgnoreCase(email);
	}

	void requireEmailFree(String email) {
		if (isEmailTaken(email)) {
			throw ApiException.conflict("email_taken", "E-mail is already registered");
		}
	}

}
