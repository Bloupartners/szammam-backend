package com.szammam.vendor.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.szammam.vendor.domain.VendorLocation;

public interface VendorLocationRepository extends JpaRepository<VendorLocation, UUID> {

    List<VendorLocation> findAllByVendorIdOrderByNameAscIdAsc(UUID vendorId);

    Optional<VendorLocation> findByIdAndVendorId(UUID id, UUID vendorId);
}
