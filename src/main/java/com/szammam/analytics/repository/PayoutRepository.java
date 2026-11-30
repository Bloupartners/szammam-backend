package com.szammam.analytics.repository;

import java.util.List;
import java.util.UUID;

import com.szammam.analytics.domain.Payout;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface PayoutRepository extends JpaRepository<Payout, UUID>, JpaSpecificationExecutor<Payout> {

	List<Payout> findAllByVendorIdOrderByPeriodStartDescIdAsc(UUID vendorId);

}
