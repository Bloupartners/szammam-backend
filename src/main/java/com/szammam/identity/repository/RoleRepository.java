package com.szammam.identity.repository;

import java.util.Optional;

import com.szammam.identity.domain.Role;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, Short> {

	Optional<Role> findByCode(String code);

}
