package com.szammam.api.common;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.szammam.analytics.domain.Payout;
import com.szammam.analytics.domain.PayoutStatus;
import com.szammam.analytics.service.AnalyticsService.SalesPoint;
import com.szammam.analytics.service.AnalyticsService.Summary;
import com.szammam.analytics.service.AnalyticsService.TopItem;
import com.szammam.analytics.service.AnalyticsService.TopVendor;
import com.szammam.order.domain.OrderStatus;

/**
 * Analytics and payout views per panel (docs/access-matrix.md, "Analytics and payouts"): vendors speak of their
 * revenue and net revenue, admins of the platform's GMV and active vendors.
 */
public final class AnalyticsViews {

    private AnalyticsViews() {
    }

    private static Map<String, Long> byStatus(Map<OrderStatus, Long> counts) {
        Map<String, Long> out = new LinkedHashMap<>();
        counts.forEach((status, n) -> out.put(status.name(), n));
        return out;
    }

    public record VendorSummaryView(LocalDate from, LocalDate to, long orders, Map<String, Long> ordersByStatus,
            long completedOrders, BigDecimal revenue, BigDecimal averageOrderValue, BigDecimal commission,
            BigDecimal netRevenue, BigDecimal cancellationRate) {

        public static VendorSummaryView from(Summary s) {
            return new VendorSummaryView(s.period().from(), s.period().to(), s.orders(), byStatus(s.ordersByStatus()),
                    s.completedOrders(), s.revenue(), s.averageOrderValue(), s.commission(),
                    s.revenue().subtract(s.commission()), s.cancellationRate());
        }
    }

    public record AdminSummaryView(LocalDate from, LocalDate to, long orders, Map<String, Long> ordersByStatus,
            long completedOrders, BigDecimal gmv, BigDecimal averageOrderValue, BigDecimal commission,
            BigDecimal cancellationRate, long activeVendors) {

        public static AdminSummaryView from(Summary s) {
            return new AdminSummaryView(s.period().from(), s.period().to(), s.orders(), byStatus(s.ordersByStatus()),
                    s.completedOrders(), s.revenue(), s.averageOrderValue(), s.commission(), s.cancellationRate(),
                    s.activeVendors());
        }
    }

    /** {@code period}: the day, or the Monday of the ISO week. */
    public record VendorSalesView(LocalDate period, long completedOrders, BigDecimal revenue) {

        public static VendorSalesView from(SalesPoint p) {
            return new VendorSalesView(p.period(), p.completedOrders(), p.revenue());
        }
    }

    public record AdminSalesView(LocalDate period, long completedOrders, BigDecimal gmv) {

        public static AdminSalesView from(SalesPoint p) {
            return new AdminSalesView(p.period(), p.completedOrders(), p.revenue());
        }
    }

    public record TopItemView(UUID menuItemId, String itemName, long quantity, BigDecimal revenue) {

        public static TopItemView from(TopItem i) {
            return new TopItemView(i.menuItemId(), i.itemName(), i.quantity(), i.revenue());
        }
    }

    public record TopVendorView(UUID vendorId, String name, long completedOrders, BigDecimal gmv, BigDecimal commission) {

        public static TopVendorView from(TopVendor v) {
            return new TopVendorView(v.vendorId(), v.name(), v.completedOrders(), v.gmv(), v.commission());
        }
    }

    public record PayoutView(UUID id, LocalDate periodStart, LocalDate periodEnd, BigDecimal grossAmount,
            BigDecimal commissionAmount, BigDecimal cashCollected, BigDecimal netAmount, PayoutStatus status,
            String bankReference, Instant paidAt, Instant createdAt) {

        public static PayoutView from(Payout p) {
            return new PayoutView(p.getId(), p.getPeriodStart(), p.getPeriodEnd(), p.getGrossAmount(),
                    p.getCommissionAmount(), p.getCashCollected(), p.getNetAmount(), p.getStatus(), p.getBankReference(),
                    p.getPaidAt(), p.getCreatedAt());
        }
    }

    public record AdminPayoutView(UUID id, UUID vendorId, LocalDate periodStart, LocalDate periodEnd,
            BigDecimal grossAmount, BigDecimal commissionAmount, BigDecimal cashCollected, BigDecimal netAmount,
            PayoutStatus status, String bankReference, Instant paidAt, Instant createdAt, Instant updatedAt) {

        public static AdminPayoutView from(Payout p) {
            return new AdminPayoutView(p.getId(), p.getVendorId(), p.getPeriodStart(), p.getPeriodEnd(),
                    p.getGrossAmount(), p.getCommissionAmount(), p.getCashCollected(), p.getNetAmount(), p.getStatus(),
                    p.getBankReference(), p.getPaidAt(), p.getCreatedAt(), p.getUpdatedAt());
        }
    }
}
