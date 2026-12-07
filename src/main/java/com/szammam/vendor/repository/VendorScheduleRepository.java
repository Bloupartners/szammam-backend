package com.szammam.vendor.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.szammam.vendor.domain.VendorSchedule;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VendorScheduleRepository extends JpaRepository<VendorSchedule, UUID> {

	List<VendorSchedule> findAllByVendorIdOrderByWeekdayAscStartTimeAsc(UUID vendorId, Limit limit);

	Optional<VendorSchedule> findByIdAndVendorId(UUID id, UUID vendorId);

	List<VendorSchedule> findAllByVendorIdAndVehicleIdAndWeekday(UUID vendorId, UUID vehicleId, short weekday);

}
