package com.szammam.vendor.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.szammam.vendor.domain.Vehicle;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VehicleRepository extends JpaRepository<Vehicle, UUID> {

	List<Vehicle> findAllByVendorIdOrderByNameAscIdAsc(UUID vendorId, Limit limit);

	Optional<Vehicle> findByIdAndVendorId(UUID id, UUID vendorId);

}
