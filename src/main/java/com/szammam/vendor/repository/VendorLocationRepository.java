package com.szammam.vendor.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.szammam.vendor.domain.VendorLocation;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VendorLocationRepository extends JpaRepository<VendorLocation, UUID> {

	List<VendorLocation> findAllByVendorIdOrderByNameAscIdAsc(UUID vendorId, Limit limit);

	Optional<VendorLocation> findByIdAndVendorId(UUID id, UUID vendorId);

}
