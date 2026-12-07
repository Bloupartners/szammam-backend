package com.szammam.api;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.szammam.AbstractApiTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Daily stock (docs/access-matrix.md, "Menu, stock and offers"), on both panels. */
class StockApiTest extends AbstractApiTest {

	private String item(Panel panel) throws Exception {
		return read(mvc.perform(bearer(json(post(panel.path("/menu/items")), """
				{"name": "Pierogi", "price": 24, "vatRate": 8}"""), panel.token())).andExpect(status().isCreated()),
				"$.id");
	}

	private String location(Panel panel) throws Exception {
		return read(mvc.perform(bearer(json(post(panel.path("/locations")),
				"""
						{"name": "Rynek", "kind": "FIXED_POINT", "addressLine": "Rynek 1", "city": "Kraków", "postalCode": "31-042"}"""),
				panel.token()))
			.andExpect(status().isCreated()), "$.id");
	}

	private ResultActions setStock(Panel panel, String body) throws Exception {
		return mvc.perform(bearer(json(put(panel.path("/stock")), body), panel.token()));
	}

	@Test
	void oneCallPerItemLocationAndDaySetsTheTotal() throws Exception {
		Panel vendor = vendorPanel(vendor().status("active").create());
		String pierogi = item(vendor);
		String rynek = location(vendor);

		String vendorWide = read(setStock(vendor, """
				{"menuItemId": "%s", "date": "2026-12-01", "quantityTotal": 50}""".formatted(pierogi))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.menuItemId").value(pierogi))
			.andExpect(jsonPath("$.locationId").doesNotExist())
			.andExpect(jsonPath("$.date").value("2026-12-01"))
			.andExpect(jsonPath("$.quantityTotal").value(50))
			.andExpect(jsonPath("$.quantityReserved").value(0))
			.andExpect(jsonPath("$.quantitySold").value(0))
			.andExpect(jsonPath("$.updatedAt").doesNotExist()), "$.id");
		// the same item and day again changes that row
		setStock(vendor, """
				{"menuItemId": "%s", "date": "2026-12-01", "quantityTotal": 40}""".formatted(pierogi))
			.andExpect(jsonPath("$.id").value(vendorWide))
			.andExpect(jsonPath("$.quantityTotal").value(40));
		// per location it is another row
		setStock(vendor, """
				{"menuItemId": "%s", "locationId": "%s", "date": "2026-12-01", "quantityTotal": 10}"""
			.formatted(pierogi, rynek)).andExpect(jsonPath("$.locationId").value(rynek));
		setStock(vendor, """
				{"menuItemId": "%s", "date": "2026-12-02", "quantityTotal": 5}""".formatted(pierogi));

		mvc.perform(bearer(get(vendor.path("/stock")).param("date", "2026-12-01"), vendor.token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(2)));
		mvc.perform(bearer(get(vendor.path("/stock")).param("date", "2026-12-01").param("locationId", rynek),
				vendor.token()))
			.andExpect(jsonPath("$", hasSize(1)));
		mvc.perform(bearer(get(vendor.path("/stock")).param("date", "2026-12-02").param("menuItemId", pierogi),
				vendor.token()))
			.andExpect(jsonPath("$[0].quantityTotal").value(5));
	}

	@Test
	void withoutADateTheListShowsTodayInWarsaw() throws Exception {
		Panel vendor = vendorPanel(vendor().create());
		String today = LocalDate.ofInstant(clock.instant(), ZoneId.of("Europe/Warsaw")).toString();
		setStock(vendor, """
				{"menuItemId": "%s", "date": "%s", "quantityTotal": 7}""".formatted(item(vendor), today));
		mvc.perform(bearer(get(vendor.path("/stock")), vendor.token()))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].date").value(today));
	}

	@Test
	void theTotalNeverDropsBelowWhatOrdersHoldAndUsedStockStays() throws Exception {
		Panel vendor = vendorPanel(vendor().create());
		String pierogi = item(vendor);
		String id = read(setStock(vendor, """
				{"menuItemId": "%s", "date": "2026-12-03", "quantityTotal": 20}""".formatted(pierogi)), "$.id");
		jdbc.update("UPDATE stock_levels SET quantity_reserved = 4, quantity_sold = 6 WHERE id = ?::uuid", id);

		setStock(vendor, """
				{"menuItemId": "%s", "date": "2026-12-03", "quantityTotal": 9}""".formatted(pierogi))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("stock_below_committed"));
		setStock(vendor, """
				{"menuItemId": "%s", "date": "2026-12-03", "quantityTotal": 10}""".formatted(pierogi))
			.andExpect(status().isOk());
		mvc.perform(bearer(delete(vendor.path("/stock/" + id)), vendor.token()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("stock_in_use"));

		String unused = read(setStock(vendor, """
				{"menuItemId": "%s", "date": "2026-12-04", "quantityTotal": 3}""".formatted(pierogi)), "$.id");
		mvc.perform(bearer(delete(vendor.path("/stock/" + unused)), vendor.token())).andExpect(status().isNoContent());
		mvc.perform(bearer(delete(vendor.path("/stock/" + unused)), vendor.token())).andExpect(status().isNotFound());
	}

	@Test
	void parallelFirstTimeSetsAllSucceedAndKeepOneRowAndReservations() throws Exception {
		Panel vendor = vendorPanel(vendor().create());
		String pierogi = item(vendor);
		String body = """
				{"menuItemId": "%s", "date": "2026-12-05", "quantityTotal": 30}""".formatted(pierogi);
		ExecutorService pool = Executors.newFixedThreadPool(8);
		try {
			List<Future<Integer>> calls = new ArrayList<>();
			for (int i = 0; i < 8; i++) {
				calls.add(pool.submit(() -> setStock(vendor, body).andReturn().getResponse().getStatus()));
			}
			for (Future<Integer> call : calls) {
				assertThat(call.get()).isEqualTo(200);
			}
		}
		finally {
			pool.shutdown();
		}
		assertThat(
				jdbc.queryForObject("SELECT count(*) FROM stock_levels WHERE stock_date = '2026-12-05'", Integer.class))
			.isEqualTo(1);

		jdbc.update("UPDATE stock_levels SET quantity_reserved = 4, quantity_sold = 6 WHERE stock_date = '2026-12-05'");
		setStock(vendor, body).andExpect(jsonPath("$.quantityReserved").value(4))
			.andExpect(jsonPath("$.quantitySold").value(6));
	}

	@Test
	void onlyOwnItemsAndLocationsAndValidQuantities() throws Exception {
		Panel vendor = vendorPanel(vendor().create());
		Panel other = vendorPanel(vendor().create());
		String own = item(vendor);
		setStock(vendor, """
				{"menuItemId": "%s", "date": "2026-12-01", "quantityTotal": 1}""".formatted(item(other)))
			.andExpect(status().isNotFound());
		setStock(vendor, """
				{"menuItemId": "%s", "locationId": "%s", "date": "2026-12-01", "quantityTotal": 1}""".formatted(own,
				location(other)))
			.andExpect(status().isNotFound());
		setStock(vendor, """
				{"menuItemId": "%s", "quantityTotal": -1}""".formatted(own)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.date").isNotEmpty())
			.andExpect(jsonPath("$.errors.quantityTotal").isNotEmpty());
		String foreignStock = read(setStock(other, """
				{"menuItemId": "%s", "date": "2026-12-01", "quantityTotal": 1}""".formatted(item(other))), "$.id");
		mvc.perform(bearer(delete(vendor.path("/stock/" + foreignStock)), vendor.token()))
			.andExpect(status().isNotFound());
		mvc.perform(bearer(delete(vendor.path("/stock/" + UUID.randomUUID())), vendor.token()))
			.andExpect(status().isNotFound());
	}

	@Test
	void adminSetsAnyVendorsStockAndAClosedVendorCannot() throws Exception {
		TestVendor closed = vendor().status("closed").create();
		Panel admin = adminPanel(closed);
		String pierogi = item(admin);
		String id = read(setStock(admin, """
				{"menuItemId": "%s", "date": "2026-12-01", "quantityTotal": 8}""".formatted(pierogi))
			.andExpect(jsonPath("$.updatedAt").isNotEmpty()), "$.id");
		mvc.perform(bearer(get(admin.path("/stock")).param("date", "2026-12-01"), admin.token()))
			.andExpect(jsonPath("$[0].updatedAt").isNotEmpty());
		mvc.perform(bearer(get(ADMIN + "/audit-logs").param("entityType", "stock_levels").param("entityId", id),
				admin.token()))
			.andExpect(jsonPath("$.content[0].newValues.quantityTotal").value(8));

		Panel vendor = vendorPanel(closed);
		mvc.perform(bearer(get(vendor.path("/stock")).param("date", "2026-12-01"), vendor.token()))
			.andExpect(jsonPath("$", hasSize(1)));
		setStock(vendor, """
				{"menuItemId": "%s", "date": "2026-12-01", "quantityTotal": 9}""".formatted(pierogi))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("vendor_closed"));
		mvc.perform(bearer(delete(vendor.path("/stock/" + id)), vendor.token())).andExpect(status().isConflict());
		mvc.perform(bearer(delete(admin.path("/stock/" + id)), admin.token())).andExpect(status().isNoContent());
	}

}
