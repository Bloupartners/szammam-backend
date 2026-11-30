package com.szammam.order.repository;

import java.util.UUID;

import com.szammam.order.domain.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

}
