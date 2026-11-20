package com.szammam.identity.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import com.szammam.identity.domain.User;

/** Soft-deleted users are excluded from every query by {@code @SQLRestriction} on {@link User}. */
public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

    Optional<User> findByPhoneNumber(String phoneNumber);

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByPhoneNumber(String phoneNumber);

    boolean existsByEmailIgnoreCase(String email);

    /** The user with roles loaded, for authentication and responses built outside the transaction. */
    @Query("select distinct u from User u left join fetch u.roles ur left join fetch ur.role where u.id = :id")
    Optional<User> findWithRolesById(UUID id);

    /** As {@link #findWithRolesById(UUID)}, by phone number. */
    @Query("select distinct u from User u left join fetch u.roles ur left join fetch ur.role where u.phoneNumber = :phoneNumber")
    Optional<User> findWithRolesByPhoneNumber(String phoneNumber);

    @Query("""
            select count(u) > 0 from User u join u.roles ur
            where ur.role.code = :roleCode""")
    boolean existsWithRole(String roleCode);
}
