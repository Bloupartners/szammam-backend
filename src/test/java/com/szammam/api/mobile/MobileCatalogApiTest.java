package com.szammam.api.mobile;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.szammam.AbstractApiTest;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** #94: what customers see before (and after) signing in. */
class MobileCatalogApiTest extends AbstractApiTest {

	private static String unique() {
		return "cat" + UUID.randomUUID().toString().substring(0, 8);
	}

	private UUID category(UUID vendorId, String name, int sortOrder, boolean active) {
		return jdbc.queryForObject("""
				INSERT INTO menu_categories (vendor_id, name, sort_order, is_active) VALUES (?, ?, ?, ?)
				RETURNING id""", UUID.class, vendorId, name, sortOrder, active);
	}

	private UUID item(UUID vendorId, UUID categoryId, String name, boolean available) {
		return jdbc.queryForObject("""
				INSERT INTO menu_items (vendor_id, category_id, name, price, vat_rate, is_available)
				VALUES (?, ?, ?, 20.00, 8.00, ?) RETURNING id""", UUID.class, vendorId, categoryId, name, available);
	}

	private UUID offer(UUID vendorId, UUID itemId, String status, Instant starts, Instant ends, Integer limit,
			int sold) {
		return jdbc.queryForObject("""
				INSERT INTO offers (vendor_id, menu_item_id, title, offer_price, quantity_limit, quantity_sold,
				                    starts_at, ends_at, status)
				VALUES (?, ?, 'Deal', 15.00, ?, ?, ?, ?, ?::offer_status) RETURNING id""", UUID.class, vendorId, itemId,
				limit, sold, java.sql.Timestamp.from(starts), java.sql.Timestamp.from(ends), status);
	}

	private UUID location(UUID vendorId, String name, boolean active) {
		return jdbc.queryForObject("""
				INSERT INTO vendor_locations (vendor_id, name, kind, address_line, city, postal_code, is_active)
				VALUES (?, ?, 'fixed_point', 'Rynek 1', 'Kraków', '31-001', ?) RETURNING id""", UUID.class, vendorId,
				name, active);
	}

	private void schedule(UUID vendorId, UUID locationId, int weekday, LocalDate validTo) {
		jdbc.update("""
				INSERT INTO vendor_schedules (vendor_id, vendor_location_id, weekday, start_time, end_time, valid_to)
				VALUES (?, ?, ?, '11:00', '15:00', ?)""", vendorId, locationId, weekday, validTo);
	}

	@Test
	void listShowsActiveVendorsByNameToAnyoneAndNothingPrivate() throws Exception {
		String tag = unique();
		String food = foodType(true);
		vendor().name(tag + " B").status("active").create();
		vendor().name(tag + " A").status("active").foodTypes(food).create();
		vendor().name(tag + " C").status("paused").create();
		vendor().name(tag + " D").create();

		mvc.perform(get(MOBILE + "/vendors").param("q", tag.toUpperCase()).param("sort", "commissionRate,desc"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].name", contains(tag + " A", tag + " B")))
			.andExpect(jsonPath("$.totalElements").value(2))
			.andExpect(jsonPath("$.content[0].foodTypes", contains(food)))
			.andExpect(jsonPath("$.content[0].offersPickup").value(true))
			.andExpect(jsonPath("$.content[0].commissionRate").doesNotExist())
			.andExpect(jsonPath("$.content[0].taxId").doesNotExist())
			.andExpect(jsonPath("$.content[0].contactPhone").doesNotExist())
			.andExpect(jsonPath("$.content[0].status").doesNotExist());

		mvc.perform(get(MOBILE + "/vendors").param("q", tag).param("foodType", food))
			.andExpect(jsonPath("$.content[*].name", contains(tag + " A")));

		// a signed-in customer sees the same
		mvc.perform(bearer(get(MOBILE + "/vendors").param("q", tag), mobileSignIn(user().create()).access()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content", hasSize(2)));
	}

	@Test
	void vendorShowsActiveLocationsAndTheScheduleInForce() throws Exception {
		UUID id = vendor().name(unique()).status("active").create().id();
		UUID open = location(id, "Rynek", true);
		UUID closed = location(id, "Old spot", false);
		LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneId.of("Europe/Warsaw"));
		schedule(id, open, 1, null);
		schedule(id, open, 2, today);
		schedule(id, open, 3, today.minusDays(1));
		schedule(id, closed, 4, null);

		mvc.perform(get(MOBILE + "/vendors/" + id))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.vendor.id").value(id.toString()))
			.andExpect(jsonPath("$.locations[*].name", contains("Rynek")))
			.andExpect(jsonPath("$.locations[0].active").doesNotExist())
			.andExpect(jsonPath("$.schedule[*].weekday", contains(1, 2)))
			.andExpect(jsonPath("$.schedule[0].startTime").value(matchesPattern("[0-9]{2}:[0-9]{2}")))
			.andExpect(jsonPath("$.schedule[0].locationId").value(open.toString()));
	}

	@Test
	void vendorsCustomersCannotSeeAreNotFound() throws Exception {
		UUID paused = vendor().status("paused").create().id();
		UUID pending = vendor().create().id();
		for (UUID id : new UUID[] { paused, pending, UUID.randomUUID() }) {
			for (String suffix : new String[] { "", "/menu", "/offers" }) {
				mvc.perform(get(MOBILE + "/vendors/" + id + suffix))
					.andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("not_found"));
			}
		}
	}

	@Test
	void menuShowsActiveCategoriesInOrderAndAvailableItemsByName() throws Exception {
		UUID id = vendor().status("active").create().id();
		UUID drinks = category(id, "Drinks", 2, true);
		UUID mains = category(id, "Mains", 1, true);
		UUID hidden = category(id, "Old menu", 0, false);
		UUID burger = item(id, mains, "Burger", true);
		item(id, mains, "Sold out today", false);
		item(id, hidden, "Retired dish", true);
		UUID cola = item(id, drinks, "Cola", true);
		UUID bread = item(id, null, "Bread", true);
		UUID deleted = item(id, mains, "Deleted dish", true);
		jdbc.update("UPDATE menu_items SET deleted_at = now() WHERE id = ?", deleted);

		mvc.perform(get(MOBILE + "/vendors/" + id + "/menu"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.categories[*].name", contains("Mains", "Drinks")))
			.andExpect(jsonPath("$.items[*].name", contains("Bread", "Burger", "Cola")))
			.andExpect(jsonPath("$.items[*].id", contains(bread.toString(), burger.toString(), cola.toString())))
			.andExpect(jsonPath("$.items[0].categoryId").doesNotExist())
			.andExpect(jsonPath("$.items[1].categoryId").value(mains.toString()))
			.andExpect(jsonPath("$.items[1].price").value(20.00))
			.andExpect(jsonPath("$.items[1].currency").value("PLN"))
			.andExpect(jsonPath("$.items[1].vatRate").doesNotExist())
			.andExpect(jsonPath("$.items[1].available").doesNotExist());
	}

	@Test
	void offersShowLiveAndAnnouncedOnesWithWhatIsLeft() throws Exception {
		UUID id = vendor().status("active").create().id();
		UUID lunch = item(id, null, "Lunch", true);
		UUID gone = item(id, null, "Gone", false);
		Instant now = clock.instant();
		Instant week = now.plus(Duration.ofDays(7));
		UUID live = offer(id, lunch, "active", now.minus(Duration.ofHours(1)), week, 30, 5);
		UUID announced = offer(id, lunch, "active", now.plus(Duration.ofDays(1)), week, null, 0);
		offer(id, lunch, "draft", now, week, null, 0);
		offer(id, lunch, "cancelled", now, week, null, 0);
		offer(id, lunch, "active", now.minus(Duration.ofDays(2)), now, null, 0);
		offer(id, lunch, "active", now.minus(Duration.ofHours(1)), week, 10, 10);
		offer(id, gone, "active", now.minus(Duration.ofHours(1)), week, null, 0);

		mvc.perform(get(MOBILE + "/vendors/" + id + "/offers"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].id", containsInAnyOrder(live.toString(), announced.toString())))
			.andExpect(jsonPath("$[0].id").value(announced.toString()))
			.andExpect(jsonPath("$[0].quantityLeft").doesNotExist())
			.andExpect(jsonPath("$[1].quantityLeft").value(25))
			.andExpect(jsonPath("$[1].itemName").value("Lunch"))
			.andExpect(jsonPath("$[1].regularPrice").value(20.00))
			.andExpect(jsonPath("$[1].offerPrice").value(15.00))
			.andExpect(jsonPath("$[1].quantitySold").doesNotExist())
			.andExpect(jsonPath("$[1].status").doesNotExist());
	}

}
