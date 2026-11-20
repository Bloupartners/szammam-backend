package com.szammam.api;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.szammam.AbstractApiTest;

/**
 * Analytics and payouts (docs/access-matrix.md, "Analytics and payouts"). Orders are placed in 2031 so that no
 * other test's orders fall into these periods.
 */
class AnalyticsApiTest extends AbstractApiTest {

    /** A menu item of the vendor, for order lines. */
    private UUID item(TestVendor vendor, String name) {
        return jdbc.queryForObject("INSERT INTO menu_items (vendor_id, name, price, vat_rate) VALUES (?, ?, 10, 8) RETURNING id",
                UUID.class, vendor.id(), name);
    }

    /**
     * An order placed at {@code placedAtWarsaw} (local time in Warsaw) with one line; completed orders get the
     * commission the order workflow records (10 % of subtotal - discount).
     */
    private UUID order(TestVendor vendor, String placedAtWarsaw, String status, UUID item, String itemName, int quantity,
            String unitPrice, String discount, String fee) {
        BigDecimal subtotal = new BigDecimal(unitPrice).multiply(BigDecimal.valueOf(quantity));
        BigDecimal total = subtotal.subtract(new BigDecimal(discount)).add(new BigDecimal(fee));
        boolean delivery = new BigDecimal(fee).signum() > 0;
        UUID customer = user().create().id();
        UUID address = delivery ? jdbc.queryForObject("""
                INSERT INTO user_locations (user_id, label, address_line, city, postal_code)
                VALUES (?, 'Home', 'ul. Długa 1', 'Kraków', '31-147') RETURNING id""", UUID.class, customer) : null;
        UUID id = jdbc.queryForObject("""
                INSERT INTO orders (order_number, user_id, vendor_id, user_location_id, fulfillment_type, status,
                                    payment_method, subtotal, discount_total, delivery_fee, total, placed_at,
                                    completed_at, cancelled_at)
                VALUES (?, ?, ?, ?, ?::fulfillment_type, ?::order_status, 'online_blik', ?, ?, ?, ?,
                        ?::timestamp AT TIME ZONE 'Europe/Warsaw',
                        CASE WHEN ? = 'completed' THEN ?::timestamp AT TIME ZONE 'Europe/Warsaw' END,
                        CASE WHEN ? = 'cancelled' THEN ?::timestamp AT TIME ZONE 'Europe/Warsaw' END)
                RETURNING id""", UUID.class,
                "A-" + UUID.randomUUID().toString().substring(0, 12), customer, vendor.id(), address,
                delivery ? "delivery" : "pickup", status, subtotal, new BigDecimal(discount), new BigDecimal(fee), total,
                placedAtWarsaw, status, placedAtWarsaw, status, placedAtWarsaw);
        jdbc.update("""
                INSERT INTO order_items (order_id, menu_item_id, item_name, unit_price, vat_rate, quantity, line_total)
                VALUES (?, ?, ?, ?, 8, ?, ?)""", id, item, itemName, new BigDecimal(unitPrice), quantity, subtotal);
        if ("completed".equals(status)) {
            BigDecimal base = subtotal.subtract(new BigDecimal(discount));
            jdbc.update("INSERT INTO commissions (order_id, vendor_id, rate, base_amount, amount) VALUES (?, ?, 10, ?, ?)",
                    id, vendor.id(), base, base.divide(BigDecimal.TEN));
        }
        return id;
    }

    /** Vendor A in May 2031: two completed orders (45 + 37), one cancelled, one pending; one completed in April. */
    private TestVendor vendorA() {
        TestVendor vendor = vendor().name("Vendor A").status("active").create();
        UUID burger = item(vendor, "Burger");
        UUID fries = item(vendor, "Fries");
        order(vendor, "2031-05-04 12:00", "completed", burger, "Burger", 2, "25.00", "5.00", "0");   // Sunday: 45
        order(vendor, "2031-05-06 13:00", "completed", fries, "Fries", 3, "10.00", "0", "7.00");     // Tuesday: 37
        order(vendor, "2031-05-06 18:00", "cancelled", burger, "Burger", 1, "20.00", "0", "0");
        order(vendor, "2031-05-12 11:00", "pending", fries, "Fries", 1, "15.00", "0", "0");
        order(vendor, "2031-04-20 12:00", "completed", burger, "Burger", 9, "25.00", "0", "0");      // before May
        return vendor;
    }

    private ResultActions as(Tokens tokens, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(bearer(request, tokens.access()));
    }

    private static MockHttpServletRequestBuilder may(MockHttpServletRequestBuilder request) {
        return request.param("from", "2031-05-01").param("to", "2031-05-31");
    }

    // ------------------------------------------------------------------ vendor

    @Test
    void aVendorSeesTheSummaryOfTheirOwnOrders() throws Exception {
        TestVendor a = vendorA();
        Tokens vendor = partnersLogin(a.owner());
        as(vendor, may(get(PARTNERS + "/vendor/analytics/summary")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2031-05-01"))
                .andExpect(jsonPath("$.to").value("2031-05-31"))
                .andExpect(jsonPath("$.orders").value(4))
                .andExpect(jsonPath("$.completedOrders").value(2))
                .andExpect(jsonPath("$.ordersByStatus.COMPLETED").value(2))
                .andExpect(jsonPath("$.ordersByStatus.CANCELLED").value(1))
                .andExpect(jsonPath("$.ordersByStatus.PENDING").value(1))
                .andExpect(jsonPath("$.revenue").value(82.0))
                .andExpect(jsonPath("$.averageOrderValue").value(41.0))
                .andExpect(jsonPath("$.commission").value(7.5))
                .andExpect(jsonPath("$.netRevenue").value(74.5))
                .andExpect(jsonPath("$.cancellationRate").value(0.25))
                .andExpect(jsonPath("$.gmv").doesNotExist())
                .andExpect(jsonPath("$.activeVendors").doesNotExist());
    }

    @Test
    void salesComeByDayOrIsoWeekWithEmptyPeriodsAsZero() throws Exception {
        Tokens vendor = partnersLogin(vendorA().owner());
        as(vendor, get(PARTNERS + "/vendor/analytics/sales").param("from", "2031-05-04").param("to", "2031-05-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].period").value("2031-05-04"))
                .andExpect(jsonPath("$[0].completedOrders").value(1))
                .andExpect(jsonPath("$[0].revenue").value(45.0))
                .andExpect(jsonPath("$[1].period").value("2031-05-05"))
                .andExpect(jsonPath("$[1].completedOrders").value(0))
                .andExpect(jsonPath("$[1].revenue").value(0.0))
                .andExpect(jsonPath("$[2].revenue").value(37.0))
                .andExpect(jsonPath("$[3].revenue").value(0.0));
        as(vendor, get(PARTNERS + "/vendor/analytics/sales").param("from", "2031-05-01").param("to", "2031-05-14")
                .param("groupBy", "WEEK"))
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].period").value("2031-04-28"))   // the Monday of the week of `from`
                .andExpect(jsonPath("$[0].revenue").value(45.0))
                .andExpect(jsonPath("$[1].period").value("2031-05-05"))
                .andExpect(jsonPath("$[1].revenue").value(37.0))
                .andExpect(jsonPath("$[2].period").value("2031-05-12"))
                .andExpect(jsonPath("$[2].completedOrders").value(0));
    }

    @Test
    void topItemsCountOnlyCompletedOrders() throws Exception {
        Tokens vendor = partnersLogin(vendorA().owner());
        as(vendor, may(get(PARTNERS + "/vendor/analytics/top-items")))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].itemName").value("Fries"))
                .andExpect(jsonPath("$[0].quantity").value(3))
                .andExpect(jsonPath("$[0].revenue").value(30.0))
                .andExpect(jsonPath("$[1].itemName").value("Burger"))
                .andExpect(jsonPath("$[1].quantity").value(2));
        as(vendor, may(get(PARTNERS + "/vendor/analytics/top-items")).param("limit", "1"))
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void daysAreWarsawDays() throws Exception {
        TestVendor vendor = vendor().create();
        UUID burger = item(vendor, "Burger");
        order(vendor, "2031-05-31 23:30", "completed", burger, "Burger", 1, "10.00", "0", "0");   // still May in Warsaw
        order(vendor, "2031-06-01 00:30", "completed", burger, "Burger", 1, "10.00", "0", "0");   // already June
        Tokens tokens = partnersLogin(vendor.owner());
        as(tokens, may(get(PARTNERS + "/vendor/analytics/summary")))
                .andExpect(jsonPath("$.completedOrders").value(1))
                .andExpect(jsonPath("$.revenue").value(10.0));
    }

    @Test
    void withoutOrdersEverythingIsZeroAndTheDefaultPeriodIsTheLast30Days() throws Exception {
        TestVendor vendor = vendor().create();
        Tokens tokens = partnersLogin(vendor.owner());
        as(tokens, get(PARTNERS + "/vendor/analytics/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orders").value(0))
                .andExpect(jsonPath("$.revenue").value(0.0))
                .andExpect(jsonPath("$.averageOrderValue").value(0.0))
                .andExpect(jsonPath("$.cancellationRate").value(0.0));
        as(tokens, get(PARTNERS + "/vendor/analytics/sales")).andExpect(jsonPath("$", hasSize(30)));
    }

    @Test
    void periodsAndLimitsAreChecked() throws Exception {
        Tokens tokens = partnersLogin(vendor().create().owner());
        as(tokens, get(PARTNERS + "/vendor/analytics/summary").param("from", "2031-05-10").param("to", "2031-05-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_range"));
        as(tokens, get(PARTNERS + "/vendor/analytics/summary").param("from", "2030-01-01").param("to", "2031-05-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_range"));
        for (String limit : new String[] { "0", "51" }) {
            as(tokens, get(PARTNERS + "/vendor/analytics/top-items").param("limit", limit))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("invalid_range"));
        }
        // only `from`: 30 days from it
        as(tokens, get(PARTNERS + "/vendor/analytics/summary").param("from", "2031-02-01"))
                .andExpect(jsonPath("$.to").value("2031-03-02"));
        as(tokens, get(PARTNERS + "/vendor/analytics/sales").param("groupBy", "YEAR"))
                .andExpect(status().isBadRequest());
        as(panelUser("VENDOR"), get(PARTNERS + "/vendor/analytics/summary"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("no_vendor"));
    }

    // ------------------------------------------------------------------ admin

    @Test
    void adminSeesThePlatformAndEachVendor() throws Exception {
        TestVendor a = vendorA();
        TestVendor b = vendor().name("Vendor B").status("active").create();
        UUID soup = item(b, "Soup");
        order(b, "2031-05-20 12:00", "completed", soup, "Soup", 10, "10.00", "0", "0");   // 100
        Tokens admin = panelUser("ADMIN");

        // 2031 orders come only from this test class; vendor A's tests and this one may both have run
        as(admin, may(get(ADMIN + "/analytics/summary")).param("vendorId", a.id().toString()))
                .andExpect(jsonPath("$.gmv").value(82.0))
                .andExpect(jsonPath("$.completedOrders").value(2))
                .andExpect(jsonPath("$.commission").value(7.5))
                .andExpect(jsonPath("$.activeVendors").value(1))
                .andExpect(jsonPath("$.revenue").doesNotExist())
                .andExpect(jsonPath("$.netRevenue").doesNotExist());
        as(admin, may(get(ADMIN + "/analytics/summary")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeVendors").isNumber());
        as(admin, may(get(ADMIN + "/analytics/top-vendors")).param("limit", "50"))
                .andExpect(jsonPath("$[?(@.vendorId == '%s')].gmv".formatted(b.id())).value(100.0))
                .andExpect(jsonPath("$[?(@.vendorId == '%s')].name".formatted(b.id())).value("Vendor B"))
                .andExpect(jsonPath("$[?(@.vendorId == '%s')].commission".formatted(a.id())).value(7.5));
        as(admin, may(get(ADMIN + "/analytics/sales")).param("vendorId", b.id().toString()).param("groupBy", "WEEK"))
                .andExpect(jsonPath("$[?(@.period == '2031-05-19')].gmv").value(100.0));
        as(admin, may(get(ADMIN + "/analytics/top-items")).param("vendorId", b.id().toString()))
                .andExpect(jsonPath("$[0].itemName").value("Soup"))
                .andExpect(jsonPath("$[0].quantity").value(10));
        as(admin, may(get(ADMIN + "/analytics/top-items"))).andExpect(status().isOk());

        as(partnersLogin(a.owner()), get(ADMIN + "/analytics/summary")).andExpect(status().isUnauthorized());
        as(partnersLogin(a.owner()), get(PARTNERS + "/vendor/analytics/top-vendors")).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ payouts

    @Test
    void payoutsAreListedOnly() throws Exception {
        TestVendor a = vendor().create();
        TestVendor b = vendor().create();
        for (TestVendor vendor : new TestVendor[] { a, b }) {
            jdbc.update("""
                    INSERT INTO payouts (vendor_id, period_start, period_end, gross_amount, commission_amount, cash_collected,
                                         net_amount, status)
                    VALUES (?, '2031-05-01', '2031-05-31', 182.00, 17.50, 25.00, 139.50, 'pending')""", vendor.id());
        }
        jdbc.update("""
                INSERT INTO payouts (vendor_id, period_start, period_end, gross_amount, commission_amount, cash_collected,
                                     net_amount, status, bank_reference, paid_at)
                VALUES (?, '2031-04-01', '2031-04-30', 50, 5, 0, 45, 'paid', 'PL-REF-1', now())""", a.id());

        Tokens vendor = partnersLogin(a.owner());
        as(vendor, get(PARTNERS + "/vendor/payouts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].periodStart").value("2031-05-01"))    // newest first
                .andExpect(jsonPath("$[0].netAmount").value(139.5))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[1].bankReference").value("PL-REF-1"))
                .andExpect(jsonPath("$[0].vendorId").doesNotExist());

        Tokens admin = panelUser("ADMIN");
        as(admin, get(ADMIN + "/payouts").param("vendorId", a.id().toString()))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].vendorId").value(a.id().toString()));
        as(admin, get(ADMIN + "/payouts").param("vendorId", a.id().toString()).param("status", "PAID"))
                .andExpect(jsonPath("$.totalElements").value(1));
        as(admin, get(ADMIN + "/payouts")).andExpect(status().isOk());
    }
}
