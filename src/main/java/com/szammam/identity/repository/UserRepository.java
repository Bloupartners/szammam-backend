package com.szammam.identity.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;

/** Soft-deleted users are excluded from every query by {@code @SQLRestriction} on {@link User}. */
public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByPhoneNumber(String phoneNumber);

    boolean existsByPhoneNumber(String phoneNumber);

    boolean existsByEmailIgnoreCase(String email);

    Page<User> findAllByStatus(UserStatus status, Pageable pageable);
}
