package com.szammam.identity.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.szammam.identity.domain.UserRole;
import com.szammam.identity.domain.UserRoleId;

public interface UserRoleRepository extends JpaRepository<UserRole, UserRoleId> {

    @Query("select ur from UserRole ur join fetch ur.role where ur.user.id = :userId order by ur.role.id")
    List<UserRole> findAllByUserIdWithRole(UUID userId);
}
