package com.szammam.catalog.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.szammam.catalog.domain.MenuItem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Live items only: soft-deleted ones are filtered out by the entity. */
public interface MenuItemRepository extends JpaRepository<MenuItem, UUID> {

	@EntityGraph(attributePaths = { "allergens", "foodType" })
	List<MenuItem> findAllByVendorIdOrderByNameAscIdAsc(UUID vendorId);

	Optional<MenuItem> findByIdAndVendorId(UUID id, UUID vendorId);

	boolean existsByCategoryId(UUID categoryId);

}
