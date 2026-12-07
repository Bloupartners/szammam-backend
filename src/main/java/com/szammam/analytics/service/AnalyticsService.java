package com.szammam.analytics.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.szammam.analytics.domain.Payout;
import com.szammam.analytics.domain.PayoutStatus;
import com.szammam.analytics.repository.PayoutRepository;
import com.szammam.common.web.ApiException;
import com.szammam.order.domain.OrderStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Analytics computed live in SQL (docs/access-matrix.md, "Analytics and payouts"). Orders
 * count by the Warsaw day they were placed; money counts only COMPLETED orders.
 * {@code vendorId} null = the whole platform.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AnalyticsService {

	public static final ZoneId ZONE = ZoneId.of("Europe/Warsaw");
	static final int DEFAULT_DAYS = 30;
	static final int MAX_DAYS = 366;
	static final int DEFAULT_LIMIT = 10;
	static final int MAX_LIMIT = 50;

	/**
	 * Sargable: raw placed_at against [:start, :end); vendor predicate only when
	 * filtering.
	 */
	private static String inPeriod(UUID vendorId) {
		// leading space: text blocks strip the trailing space of "AND "
		return " o.placed_at >= :start AND o.placed_at < :end"
				+ (vendorId == null ? "" : " AND o.vendor_id = :vendorId");
	}

	private final NamedParameterJdbcTemplate jdbc;

	private final Clock clock;

	private final PayoutRepository payoutRepository;

	public enum GroupBy {

		DAY, WEEK

	}

	/** Inclusive Warsaw days. */
	public record Period(LocalDate from, LocalDate to) {
	}

	public record Summary(Period period, long orders, Map<OrderStatus, Long> ordersByStatus, long completedOrders,
			BigDecimal revenue, BigDecimal averageOrderValue, BigDecimal commission, BigDecimal cancellationRate,
			long activeVendors) {
	}

	public record SalesPoint(LocalDate period, long completedOrders, BigDecimal revenue) {
	}

	public record TopItem(UUID menuItemId, String itemName, long quantity, BigDecimal revenue) {
	}

	public record TopVendor(UUID vendorId, String name, long completedOrders, BigDecimal gmv, BigDecimal commission) {
	}

	/**
	 * Defaults: up to today, 30 days. At most {@value #MAX_DAYS} days, from not after to.
	 */
	public Period period(LocalDate from, LocalDate to) {
		LocalDate end = to != null ? to
				: (from != null ? from.plusDays(DEFAULT_DAYS - 1) : LocalDate.ofInstant(clock.instant(), ZONE));
		LocalDate start = from != null ? from : end.minusDays(DEFAULT_DAYS - 1);
		if (end.isBefore(start)) {
			throw ApiException.badRequest("invalid_range", "to must not be before from");
		}
		if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) {
			throw ApiException.badRequest("invalid_range", "A period is at most " + MAX_DAYS + " days");
		}
		return new Period(start, end);
	}

	public Summary summary(UUID vendorId, Period period) {
		MapSqlParameterSource params = params(vendorId, period);
		Map<OrderStatus, Long> byStatus = new EnumMap<>(OrderStatus.class);
		for (OrderStatus status : OrderStatus.values()) {
			byStatus.put(status, 0L);
		}
		BigDecimal[] revenue = { BigDecimal.ZERO };
		long[] activeVendors = { 0 };
		// One scan: per-status rows plus the grand-total row (status null) carrying
		// active vendors.
		jdbc.query("""
				SELECT o.status::text AS status, count(*) AS n, coalesce(sum(o.total), 0) AS total,
				       count(DISTINCT o.vendor_id) FILTER (WHERE o.status = 'completed') AS vendors
				FROM orders o WHERE """ + inPeriod(vendorId) + " GROUP BY GROUPING SETS ((o.status), ())", params,
				row -> {
					String s = row.getString("status");
					if (s == null) {
						activeVendors[0] = row.getLong("vendors");
						return;
					}
					OrderStatus status = OrderStatus.valueOf(s.toUpperCase());
					byStatus.put(status, row.getLong("n"));
					if (status == OrderStatus.COMPLETED) {
						revenue[0] = row.getBigDecimal("total");
					}
				});
		long orders = byStatus.values().stream().mapToLong(Long::longValue).sum();
		long completed = byStatus.get(OrderStatus.COMPLETED);
		BigDecimal commission = jdbc.queryForObject("""
				SELECT coalesce(sum(c.amount), 0) FROM commissions c JOIN orders o ON o.id = c.order_id
				WHERE o.status = 'completed' AND """ + inPeriod(vendorId), params, BigDecimal.class);
		long lost = byStatus.get(OrderStatus.CANCELLED) + byStatus.get(OrderStatus.REJECTED)
				+ byStatus.get(OrderStatus.NO_SHOW);
		return new Summary(period, orders, byStatus, completed, money(revenue[0]), completed == 0
				? money(BigDecimal.ZERO) : revenue[0].divide(BigDecimal.valueOf(completed), 2, RoundingMode.HALF_UP),
				money(commission),
				orders == 0 ? BigDecimal.ZERO.setScale(4)
						: BigDecimal.valueOf(lost).divide(BigDecimal.valueOf(orders), 4, RoundingMode.HALF_UP),
				activeVendors[0]);
	}

	/**
	 * Completed orders and revenue per day or ISO week (from Monday); periods without
	 * orders are 0.
	 */
	public List<SalesPoint> sales(UUID vendorId, Period period, GroupBy groupBy) {
		MapSqlParameterSource params = params(vendorId, period).addValue("unit",
				groupBy == GroupBy.WEEK ? "week" : "day");
		Map<LocalDate, SalesPoint> found = new HashMap<>();
		jdbc.query("""
				SELECT date_trunc(:unit, o.placed_at AT TIME ZONE 'Europe/Warsaw')::date AS period, count(*) AS n,
				       sum(o.total) AS total
				FROM orders o WHERE o.status = 'completed' AND """ + inPeriod(vendorId) + " GROUP BY 1", params,
				row -> {
					LocalDate day = row.getObject("period", LocalDate.class);
					found.put(day, new SalesPoint(day, row.getLong("n"), money(row.getBigDecimal("total"))));
				});
		List<SalesPoint> series = new ArrayList<>();
		LocalDate cursor = groupBy == GroupBy.WEEK
				? period.from().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) : period.from();
		while (!cursor.isAfter(period.to())) {
			series.add(found.getOrDefault(cursor, new SalesPoint(cursor, 0, money(BigDecimal.ZERO))));
			cursor = groupBy == GroupBy.WEEK ? cursor.plusWeeks(1) : cursor.plusDays(1);
		}
		return series;
	}

	/** Items of completed orders, most sold first; the name is the latest one ordered. */
	public List<TopItem> topItems(UUID vendorId, Period period, Integer limit) {
		MapSqlParameterSource params = params(vendorId, period).addValue("limit", limit(limit));
		return jdbc.query("""
				SELECT oi.menu_item_id, (array_agg(oi.item_name ORDER BY o.placed_at DESC))[1] AS item_name,
				       sum(oi.quantity) AS quantity, sum(oi.line_total) AS revenue
				FROM order_items oi JOIN orders o ON o.id = oi.order_id
				WHERE o.status = 'completed' AND """ + inPeriod(vendorId) + """

				GROUP BY oi.menu_item_id
				ORDER BY sum(oi.quantity) DESC, sum(oi.line_total) DESC, oi.menu_item_id
				LIMIT :limit""", params, (row, n) -> new TopItem(row.getObject("menu_item_id", UUID.class),
				row.getString("item_name"), row.getLong("quantity"), money(row.getBigDecimal("revenue"))));
	}

	/** ADMIN: vendors by GMV of completed orders. */
	public List<TopVendor> topVendors(Period period, Integer limit) {
		UUID vendorId = null;
		MapSqlParameterSource params = params(vendorId, period).addValue("limit", limit(limit));
		return jdbc.query("""
				SELECT o.vendor_id, v.name, count(*) AS n, sum(o.total) AS gmv, coalesce(sum(c.amount), 0) AS commission
				FROM orders o JOIN vendors v ON v.id = o.vendor_id LEFT JOIN commissions c ON c.order_id = o.id
				WHERE o.status = 'completed' AND """ + inPeriod(vendorId) + """

				GROUP BY o.vendor_id, v.name
				ORDER BY sum(o.total) DESC, o.vendor_id
				LIMIT :limit""", params,
				(row, n) -> new TopVendor(row.getObject("vendor_id", UUID.class), row.getString("name"),
						row.getLong("n"), money(row.getBigDecimal("gmv")), money(row.getBigDecimal("commission"))));
	}

	/**
	 * Payouts, optionally one vendor's and/or one status; ordering comes from the
	 * pageable.
	 */
	public Page<Payout> payouts(UUID vendorId, PayoutStatus status, Pageable pageable) {
		Specification<Payout> spec = Specification.unrestricted();
		if (vendorId != null) {
			spec = spec.and((root, query, cb) -> cb.equal(root.get("vendorId"), vendorId));
		}
		if (status != null) {
			spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
		}
		return payoutRepository.findAll(spec, pageable);
	}

	private static MapSqlParameterSource params(UUID vendorId, Period period) {
		MapSqlParameterSource params = new MapSqlParameterSource()
			.addValue("start", period.from().atStartOfDay(ZONE).toOffsetDateTime())
			.addValue("end", period.to().plusDays(1).atStartOfDay(ZONE).toOffsetDateTime());
		return vendorId == null ? params : params.addValue("vendorId", vendorId);
	}

	private static int limit(Integer limit) {
		int value = limit == null ? DEFAULT_LIMIT : limit;
		if (value < 1 || value > MAX_LIMIT) {
			throw ApiException.badRequest("invalid_range", "limit is 1-" + MAX_LIMIT);
		}
		return value;
	}

	private static BigDecimal money(BigDecimal value) {
		return value.setScale(2, RoundingMode.HALF_UP);
	}

}
