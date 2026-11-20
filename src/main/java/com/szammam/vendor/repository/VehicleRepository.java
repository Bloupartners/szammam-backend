package com.szammam.vendor.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.szammam.vendor.domain.Vehicle;

public interface VehicleRepository extends JpaRepository<Vehicle, UUID> {

    List<Vehicle> findAllByVendorIdOrderByNameAscIdAsc(UUID vendorId);

    Optional<Vehicle> findByIdAndVendorId(UUID id, UUID vendorId);
}
