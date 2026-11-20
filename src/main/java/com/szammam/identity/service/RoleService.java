package com.szammam.identity.service;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.Role;
import com.szammam.identity.repository.RoleRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoleService {

    private final RoleRepository roleRepository;

    public List<Role> findAll() {
        return roleRepository.findAll(Sort.by("id"));
    }

    public Optional<Role> findByCode(String code) {
        return roleRepository.findByCode(code);
    }

    public Role getByCode(String code) {
        return roleRepository.findByCode(code).orElseThrow(() -> ApiException.notFound("Role", code));
    }
}
