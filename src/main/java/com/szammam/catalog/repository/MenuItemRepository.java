package com.szammam.catalog.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.szammam.catalog.domain.MenuItem;

/** Live items only: soft-deleted ones are filtered out by the entity. */
public interface MenuItemRepository extends JpaRepository<MenuItem, UUID> {

    List<MenuItem> findAllByVendorIdOrderByNameAscIdAsc(UUID vendorId);

    Optional<MenuItem> findByIdAndVendorId(UUID id, UUID vendorId);

    boolean existsByCategoryId(UUID categoryId);
}
