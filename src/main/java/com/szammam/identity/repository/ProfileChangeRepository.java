package com.szammam.identity.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.szammam.identity.domain.ConfirmationType;
import com.szammam.identity.domain.ProfileChange;
import com.szammam.identity.domain.ProfileChangeStatus;
import com.szammam.identity.domain.ProfileField;

public interface ProfileChangeRepository extends JpaRepository<ProfileChange, UUID> {

    Optional<ProfileChange> findByTokenHash(String tokenHash);

    Optional<ProfileChange> findByUserIdAndFieldAndStatus(UUID userId, ProfileField field, ProfileChangeStatus status);

    List<ProfileChange> findAllByUserIdAndStatusOrderByCreatedAtAsc(UUID userId, ProfileChangeStatus status);

    List<ProfileChange> findAllByConfirmationAndStatusOrderByCreatedAtAsc(ConfirmationType confirmation,
            ProfileChangeStatus status);
}
