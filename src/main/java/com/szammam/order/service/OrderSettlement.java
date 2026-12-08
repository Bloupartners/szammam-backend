package com.szammam.order.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

import com.szammam.common.web.ApiException;
import com.szammam.order.domain.Commission;
import com.szammam.order.domain.Order;
import com.szammam.order.domain.Payment;
import com.szammam.order.domain.PaymentStatus;
import com.szammam.order.repository.CommissionRepository;
import com.szammam.order.repository.PaymentRepository;
import com.szammam.vendor.repository.VendorRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * What completing an order records: the payment taken at hand-over, and the platform's
 * commission. Runs inside {@link OrderService}'s transaction.
 */
@Component
@RequiredArgsConstructor
class OrderSettlement {

	private final PaymentRepository paymentRepository;

	private final CommissionRepository commissionRepository;

	private final VendorRepository vendorRepository;

	/**
	 * Payment on pickup is taken at hand-over; every completed order owes the platform
	 * its commission (rate × (subtotal − discounts), half-up to the grosz), once.
	 */
	void settle(Order order, Instant now) {
		if (order.getPaymentMethod().isOnPickup() && order.getPaymentStatus() == PaymentStatus.UNPAID) {
			paymentRepository
				.save(new Payment(order.getId(), order.getPaymentMethod(), order.getTotal(), order.getCurrency(), now));
			order.setPaymentStatus(PaymentStatus.PAID);
		}
		if (!commissionRepository.existsByOrderId(order.getId())) {
			BigDecimal rate = vendorRepository.findById(order.getVendorId())
				.map(vendor -> vendor.getCommissionRate())
				.orElseThrow(() -> {
					// scanPickupCode commits on ApiException (audit); a missing vendor
					// must not commit anything
					TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
					return ApiException.notFound("Vendor", order.getVendorId());
				});
			BigDecimal base = order.getSubtotal().subtract(order.getDiscountTotal());
			BigDecimal amount = base.multiply(rate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
			commissionRepository.save(new Commission(order.getId(), order.getVendorId(), rate, base, amount));
		}
	}

}
