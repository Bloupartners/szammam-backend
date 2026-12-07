package com.szammam.analytics.repository;

import java.util.UUID;

import com.szammam.analytics.domain.Payout;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface PayoutRepository extends JpaRepository<Payout, UUID>, JpaSpecificationExecutor<Payout> {

	Page<Payout> findAllByVendorId(UUID vendorId, Pageable pageable);

}
