package com.szammam.api.partners;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.szammam.analytics.repository.PayoutRepository;
import com.szammam.analytics.service.AnalyticsService;
import com.szammam.api.common.AnalyticsViews.PayoutView;
import com.szammam.api.common.AnalyticsViews.TopItemView;
import com.szammam.api.common.AnalyticsViews.VendorSalesView;
import com.szammam.api.common.AnalyticsViews.VendorSummaryView;
import com.szammam.api.docs.ApiErrors;
import com.szammam.common.web.PageResponse;
import com.szammam.security.AuthUser;
import com.szammam.vendor.service.VendorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The vendor's own figures and payouts (read-only). */
@Tag(name = "Analytics", description = "The vendor's own sales figures and payouts")
@RestController
@RequestMapping("/api/partners/v1/vendor")
@RequiredArgsConstructor
class PartnersAnalyticsController {

	private final VendorService vendorService;

	private final AnalyticsService analyticsService;

	private final PayoutRepository payoutRepository;

	@Operation(summary = "Sales summary",
			description = "Orders placed in the period (Warsaw days, inclusive; default the last 30 days, at most 366); money from completed orders only.")
	@ApiErrors({ "no_vendor", "invalid_range" })
	@GetMapping("/analytics/summary")
	VendorSummaryView summary(@AuthenticationPrincipal AuthUser me,
			@Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate from,
			@Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate to) {
		return VendorSummaryView
			.from(analyticsService.summary(vendorService.ownId(me.id()), analyticsService.period(from, to)));
	}

	@Operation(summary = "Sales by day or week",
			description = "Completed orders and revenue per day, or per ISO week (period = its Monday). Periods without orders are 0.")
	@ApiErrors({ "no_vendor", "invalid_range" })
	@GetMapping("/analytics/sales")
	List<VendorSalesView> sales(@AuthenticationPrincipal AuthUser me,
			@Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate from,
			@Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate to,
			@RequestParam(defaultValue = "DAY") AnalyticsService.GroupBy groupBy) {
		return analyticsService.sales(vendorService.ownId(me.id()), analyticsService.period(from, to), groupBy)
			.stream()
			.map(VendorSalesView::from)
			.toList();
	}

	@Operation(summary = "Best-selling items", description = "By quantity in completed orders. limit 1-50, default 10.")
	@ApiErrors({ "no_vendor", "invalid_range" })
	@GetMapping("/analytics/top-items")
	List<TopItemView> topItems(@AuthenticationPrincipal AuthUser me,
			@Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate from,
			@Parameter(description = "yyyy-MM-dd") @RequestParam(required = false) LocalDate to,
			@RequestParam(required = false) Integer limit) {
		return analyticsService.topItems(vendorService.ownId(me.id()), analyticsService.period(from, to), limit)
			.stream()
			.map(TopItemView::from)
			.toList();
	}

	@Operation(summary = "Own payouts",
			description = "Newest period first by default. Created by settlement; read-only.")
	@ApiErrors({ "no_vendor", "invalid_sort" })
	@GetMapping("/payouts")
	PageResponse<PayoutView> payouts(@AuthenticationPrincipal AuthUser me, @ParameterObject @PageableDefault(size = 20,
			sort = "periodStart", direction = Sort.Direction.DESC) Pageable pageable) {
		return PageResponse.of(payoutRepository.findAllByVendorId(vendorService.ownId(me.id()), pageable), PayoutView::from);
	}

}
