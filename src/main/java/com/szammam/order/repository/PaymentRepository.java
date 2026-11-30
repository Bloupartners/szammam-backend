package com.szammam.order.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.szammam.order.domain.Payment;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

}
