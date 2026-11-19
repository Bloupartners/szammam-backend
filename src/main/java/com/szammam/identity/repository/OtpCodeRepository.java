package com.szammam.identity.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.domain.OtpPurpose;

public interface OtpCodeRepository extends JpaRepository<OtpCode, UUID> {

    /** The most recent unused code; id (UUIDv7, time-ordered) breaks ties within one transaction. */
    Optional<OtpCode> findFirstByPhoneNumberAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(String phoneNumber,
            OtpPurpose purpose);
}
