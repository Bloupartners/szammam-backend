package com.szammam.catalog.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.szammam.catalog.domain.MenuCategory;

public interface MenuCategoryRepository extends JpaRepository<MenuCategory, UUID> {

    List<MenuCategory> findAllByVendorIdOrderBySortOrderAscNameAsc(UUID vendorId);

    Optional<MenuCategory> findByIdAndVendorId(UUID id, UUID vendorId);
}
