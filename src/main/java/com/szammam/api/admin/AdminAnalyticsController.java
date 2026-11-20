package com.szammam.api.admin;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.analytics.domain.Payout;
import com.szammam.analytics.domain.PayoutStatus;
import com.szammam.analytics.repository.PayoutRepository;
import com.szammam.analytics.service.AnalyticsService;
import com.szammam.api.common.AnalyticsViews.AdminPayoutView;
import com.szammam.api.common.AnalyticsViews.AdminSalesView;
import com.szammam.api.common.AnalyticsViews.AdminSummaryView;
import com.szammam.api.common.AnalyticsViews.TopItemView;
import com.szammam.api.common.AnalyticsViews.TopVendorView;
import com.szammam.api.docs.ApiErrors;
import com.szammam.common.web.PageResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** ADMIN and OWNER: platform figures (or one vendor's) and every payout (read-only). */
@Tag(name = "Analytics", description = "Platform figures and payouts")
@RestController
@RequestMapping("/api/admin/v1")
@RequiredArgsConstructor
class AdminAnalyticsController {

    private final AnalyticsService analyticsService;
    private final PayoutRepository payoutRepository;

    @Operation(summary = "Platform summary", description = "Orders placed in the period (Warsaw days, inclusive; default the last 30 days, at most 366); GMV and commission from completed orders. vendorId: one vendor only.")
    @ApiErrors({"invalid_range"})
    @GetMapping("/analytics/summary")
    AdminSummaryView summary(@RequestParam(required = false) UUID vendorId,
            @Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate from,
            @Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate to) {
        return AdminSummaryView.from(analyticsService.summary(vendorId, analyticsService.period(from, to)));
    }

    @Operation(summary = "GMV by day or week", description = "Completed orders and GMV per day, or per ISO week (period = its Monday). Periods without orders are 0.")
    @ApiErrors({"invalid_range"})
    @GetMapping("/analytics/sales")
    List<AdminSalesView> sales(@RequestParam(required = false) UUID vendorId,
            @Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate from,
            @Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "DAY") AnalyticsService.GroupBy groupBy) {
        return analyticsService.sales(vendorId, analyticsService.period(from, to), groupBy).stream()
                .map(AdminSalesView::from).toList();
    }

    @Operation(summary = "Best-selling items", description = "By quantity in completed orders. limit 1-50, default 10.")
    @ApiErrors({"invalid_range"})
    @GetMapping("/analytics/top-items")
    List<TopItemView> topItems(@RequestParam(required = false) UUID vendorId,
            @Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate from,
            @Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) Integer limit) {
        return analyticsService.topItems(vendorId, analyticsService.period(from, to), limit).stream()
                .map(TopItemView::from).toList();
    }

    @Operation(summary = "Top vendors", description = "By GMV of completed orders. limit 1-50, default 10.")
    @ApiErrors({"invalid_range"})
    @GetMapping("/analytics/top-vendors")
    List<TopVendorView> topVendors(@Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate from,
            @Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) Integer limit) {
        return analyticsService.topVendors(analyticsService.period(from, to), limit).stream()
                .map(TopVendorView::from).toList();
    }

    @Operation(summary = "Payouts", description = "Newest period first by default. Created by settlement; read-only.")
    @ApiErrors({"invalid_sort"})
    @GetMapping("/payouts")
    PageResponse<AdminPayoutView> payouts(@RequestParam(required = false) UUID vendorId,
            @RequestParam(required = false) PayoutStatus status,
            @ParameterObject @PageableDefault(size = 20, sort = "periodStart", direction = Sort.Direction.DESC) Pageable pageable) {
        Specification<Payout> spec = Specification.unrestricted();
        if (vendorId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("vendorId"), vendorId));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        return PageResponse.of(payoutRepository.findAll(spec, pageable), AdminPayoutView::from);
    }
}
