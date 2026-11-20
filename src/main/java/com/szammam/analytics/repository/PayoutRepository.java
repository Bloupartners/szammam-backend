package com.szammam.analytics.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.szammam.analytics.domain.Payout;

public interface PayoutRepository extends JpaRepository<Payout, UUID>, JpaSpecificationExecutor<Payout> {

    List<Payout> findAllByVendorIdOrderByPeriodStartDescIdAsc(UUID vendorId);
}
