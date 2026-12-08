package com.szammam.order.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.szammam.order.domain.Commission;
import com.szammam.order.domain.Order;
import com.szammam.order.domain.Payment;
import com.szammam.order.domain.PaymentMethod;
import com.szammam.order.domain.PaymentStatus;
import com.szammam.order.repository.CommissionRepository;
import com.szammam.order.repository.PaymentRepository;
import com.szammam.vendor.domain.Vendor;
import com.szammam.vendor.repository.VendorRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** #49: settlement on its own, without a database. */
class OrderSettlementTest {

	private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");

	private final PaymentRepository payments = mock(PaymentRepository.class);

	private final CommissionRepository commissions = mock(CommissionRepository.class);

	private final VendorRepository vendors = mock(VendorRepository.class);

	private final OrderSettlement settlement = new OrderSettlement(payments, commissions, vendors);

	private Order order(PaymentMethod method, PaymentStatus status, String subtotal, String discount, String rate) {
		Order order = mock(Order.class);
		UUID vendorId = UUID.randomUUID();
		when(order.getId()).thenReturn(UUID.randomUUID());
		when(order.getVendorId()).thenReturn(vendorId);
		when(order.getPaymentMethod()).thenReturn(method);
		when(order.getPaymentStatus()).thenReturn(status);
		when(order.getTotal()).thenReturn(new BigDecimal("40.00"));
		when(order.getCurrency()).thenReturn("PLN");
		when(order.getSubtotal()).thenReturn(new BigDecimal(subtotal));
		when(order.getDiscountTotal()).thenReturn(new BigDecimal(discount));
		Vendor vendor = mock(Vendor.class);
		when(vendor.getCommissionRate()).thenReturn(new BigDecimal(rate));
		when(vendors.findById(vendorId)).thenReturn(Optional.of(vendor));
		return order;
	}

	@Test
	void commissionIsTheRateOfTheDiscountedSubtotalRoundedHalfUp() {
		Order order = order(PaymentMethod.ONLINE_CARD, PaymentStatus.PAID, "33.35", "0.00", "10.00");

		settlement.settle(order, NOW);

		ArgumentCaptor<Commission> saved = ArgumentCaptor.forClass(Commission.class);
		verify(commissions).save(saved.capture());
		assertThat(saved.getValue().getBaseAmount()).isEqualByComparingTo("33.35");
		// 10 % of 33.35 is 3.335, rounded half-up to the grosz
		assertThat(saved.getValue().getAmount()).isEqualByComparingTo("3.34");
		verify(payments, never()).save(any());
	}

	@Test
	void discountsAreNotCommissioned() {
		Order order = order(PaymentMethod.ONLINE_CARD, PaymentStatus.PAID, "50.00", "10.00", "12.50");

		settlement.settle(order, NOW);

		ArgumentCaptor<Commission> saved = ArgumentCaptor.forClass(Commission.class);
		verify(commissions).save(saved.capture());
		assertThat(saved.getValue().getBaseAmount()).isEqualByComparingTo("40.00");
		assertThat(saved.getValue().getAmount()).isEqualByComparingTo("5.00");
	}

	@Test
	void anUnpaidPickupOrderIsPaidAtHandOver() {
		Order order = order(PaymentMethod.CASH_ON_PICKUP, PaymentStatus.UNPAID, "40.00", "0.00", "10.00");

		settlement.settle(order, NOW);

		ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
		verify(payments).save(saved.capture());
		assertThat(saved.getValue().getAmount()).isEqualByComparingTo("40.00");
		verify(order).setPaymentStatus(PaymentStatus.PAID);
	}

	@Test
	void aCommissionIsRecordedOnce() {
		Order order = order(PaymentMethod.ONLINE_CARD, PaymentStatus.PAID, "40.00", "0.00", "10.00");
		when(commissions.existsByOrderId(order.getId())).thenReturn(true);

		settlement.settle(order, NOW);

		verify(commissions, never()).save(any());
	}

}
