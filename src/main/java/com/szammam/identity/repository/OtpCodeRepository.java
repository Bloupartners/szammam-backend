package com.szammam.identity.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.domain.OtpPurpose;

import jakarta.persistence.LockModeType;

public interface OtpCodeRepository extends JpaRepository<OtpCode, UUID> {

    /** The most recent unused code; id (UUIDv7, time-ordered) breaks ties within one transaction. */
    Optional<OtpCode> findFirstByPhoneNumberAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(String phoneNumber,
            OtpPurpose purpose);

    /**
     * Same as above, locked ({@code FOR UPDATE}) until the transaction ends, so parallel guesses are checked one
     * after another and every attempt is counted.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<OtpCode> findTopByPhoneNumberAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(String phoneNumber,
            OtpPurpose purpose);

    /** Codes that expire after the given moment, i.e. were issued after {@code moment - ttl}. */
    List<OtpCode> findAllByPhoneNumberAndPurposeAndExpiresAtAfter(String phoneNumber, OtpPurpose purpose,
            Instant moment);
}
