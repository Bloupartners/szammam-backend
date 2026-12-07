package com.szammam.api;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.szammam.AbstractApiTest;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Menu categories, menu items and allergens (docs/access-matrix.md, "Menu, stock and
 * offers"), on both panels.
 */
class MenuApiTest extends AbstractApiTest {

	private ResultActions send(Panel panel, String path, String body) throws Exception {
		return mvc.perform(bearer(
				json(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(panel.path(path)), body),
				panel.token()));
	}

	private ResultActions patchJson(Panel panel, String path, String body) throws Exception {
		return mvc.perform(bearer(json(patch(panel.path(path)), body), panel.token()));
	}

	private String category(Panel panel, String name) throws Exception {
		return read(
				send(panel, "/menu/categories", "{\"name\": \"%s\"}".formatted(name)).andExpect(status().isCreated()),
				"$.id");
	}

	private String item(Panel panel, String body) throws Exception {
		return read(send(panel, "/menu/items", body).andExpect(status().isCreated()), "$.id");
	}

	// ------------------------------------------------------------------ categories

	@Test
	void vendorManagesMenuCategories() throws Exception {
		Panel vendor = vendorPanel(vendor().status("active").create());
		String drinks = read(send(vendor, "/menu/categories", "{\"name\": \"Napoje\", \"sortOrder\": 20}")
			.andExpect(status().isCreated())
			.andExpect(header().exists("Location"))
			.andExpect(jsonPath("$.name").value("Napoje"))
			.andExpect(jsonPath("$.sortOrder").value(20))
			.andExpect(jsonPath("$.active").value(true))
			.andExpect(jsonPath("$.updatedAt").doesNotExist()), "$.id");
		category(vendor, "Burgery");

		mvc.perform(bearer(get(vendor.path("/menu/categories")), vendor.token()))
			.andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[0].name").value("Burgery")); // by sortOrder (0 before
																// 20), then name
		patchJson(vendor, "/menu/categories/" + drinks, "{\"name\": \"Zimne napoje\", \"active\": false}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.active").value(false));
		mvc.perform(bearer(get(vendor.path("/menu/categories/" + drinks)), vendor.token()))
			.andExpect(jsonPath("$.name").value("Zimne napoje"));
		mvc.perform(bearer(delete(vendor.path("/menu/categories/" + drinks)), vendor.token()))
			.andExpect(status().isNoContent());
		send(vendor, "/menu/categories", "{\"name\": \" \"}").andExpect(status().isBadRequest());
	}

	@Test
	void aCategoryWithLiveItemsCannotBeDeletedButOneWithOnlyDeletedItemsCan() throws Exception {
		Panel vendor = vendorPanel(vendor().create());
		String burgers = category(vendor, "Burgery");
		String classic = item(vendor, """
				{"name": "Classic", "price": 29.00, "vatRate": 8, "categoryId": "%s"}""".formatted(burgers));

		mvc.perform(bearer(delete(vendor.path("/menu/categories/" + burgers)), vendor.token()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("category_in_use"));
		mvc.perform(bearer(delete(vendor.path("/menu/items/" + classic)), vendor.token()))
			.andExpect(status().isNoContent());
		mvc.perform(bearer(delete(vendor.path("/menu/categories/" + burgers)), vendor.token()))
			.andExpect(status().isNoContent());
	}

	// ------------------------------------------------------------------ items

	@Test
	void vendorManagesMenuItemsWithAllergensAndFoodTypes() throws Exception {
		Panel vendor = vendorPanel(vendor().status("active").create());
		String burgers = category(vendor, "Burgery");
		String food = foodType(true);

		String id = read(send(vendor, "/menu/items", """
				{"name": "Smash Classic", "description": "Two patties", "price": 29.5, "vatRate": 8,
				 "categoryId": "%s", "foodType": "%s", "imageUrl": "https://cdn.example.com/classic.jpg",
				 "allergens": ["gluten", "milk", "mustard"]}""".formatted(burgers, food))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.name").value("Smash Classic"))
			.andExpect(jsonPath("$.price").value(29.5))
			.andExpect(jsonPath("$.currency").value("PLN"))
			.andExpect(jsonPath("$.vatRate").value(8.0))
			.andExpect(jsonPath("$.categoryId").value(burgers))
			.andExpect(jsonPath("$.foodType").value(food))
			.andExpect(jsonPath("$.allergens", hasSize(3)))
			.andExpect(jsonPath("$.allergens[0]").value("gluten")) // in allergen order
			.andExpect(jsonPath("$.available").value(true))
			.andExpect(jsonPath("$.updatedAt").doesNotExist()), "$.id");

		patchJson(vendor, "/menu/items/" + id, """
				{"price": 31, "categoryId": "", "foodType": "", "description": "", "allergens": ["gluten"],
				 "imageUrl": "", "available": false}""").andExpect(status().isOk())
			.andExpect(jsonPath("$.price").value(31.0))
			.andExpect(jsonPath("$.categoryId").doesNotExist())
			.andExpect(jsonPath("$.foodType").doesNotExist())
			.andExpect(jsonPath("$.description").doesNotExist())
			.andExpect(jsonPath("$.imageUrl").doesNotExist())
			.andExpect(jsonPath("$.allergens", hasSize(1)))
			.andExpect(jsonPath("$.available").value(false));
		mvc.perform(bearer(get(vendor.path("/menu/items")), vendor.token())).andExpect(jsonPath("$", hasSize(1)));
		mvc.perform(bearer(get(vendor.path("/menu/items")).param("categoryId", burgers), vendor.token()))
			.andExpect(jsonPath("$", hasSize(0)));
		mvc.perform(bearer(get(vendor.path("/menu/items/" + id)), vendor.token())).andExpect(status().isOk());
		patchJson(vendor, "/menu/items/" + id, "{\"currency\": \"EUR\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("malformed_request"));
	}

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@Test
	void listingMenuItemsLoadsAllergensAndFoodTypesWithoutExtraStatements() throws Exception {
		Panel vendor = vendorPanel(vendor().status("active").create());
		var stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		stats.setStatisticsEnabled(true);
		try {
			long empty = listStatements(vendor, stats);
			addItems(vendor, 3);
			// batch fetching keeps the count flat in N, so compare with an empty list: no
			// extra loads
			assertThat(listStatements(vendor, stats)).isEqualTo(empty);
		}
		finally {
			stats.setStatisticsEnabled(false);
		}
	}

	private void addItems(Panel vendor, int count) throws Exception {
		for (int i = 0; i < count; i++) {
			item(vendor, """
					{"name": "Item", "price": 10, "vatRate": 8, "foodType": "%s", "allergens": ["gluten", "milk"]}"""
				.formatted(foodType(true)));
		}
	}

	private long listStatements(Panel vendor, org.hibernate.stat.Statistics stats) throws Exception {
		stats.clear();
		mvc.perform(bearer(get(vendor.path("/menu/items")), vendor.token())).andExpect(status().isOk());
		return stats.getPrepareStatementCount();
	}

	@Test
	void menuItemsAreValidated() throws Exception {
		Panel vendor = vendorPanel(vendor().create());
		Panel other = vendorPanel(vendor().create());
		send(vendor, "/menu/items", """
				{"name": "", "price": -1, "vatRate": 100, "imageUrl": "ftp://x"}""").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.name").isNotEmpty())
			.andExpect(jsonPath("$.errors.price").isNotEmpty())
			.andExpect(jsonPath("$.errors.vatRate").isNotEmpty())
			.andExpect(jsonPath("$.errors.imageUrl").isNotEmpty());
		send(vendor, "/menu/items", "{\"name\": \"X\"}").andExpect(jsonPath("$.errors.price").isNotEmpty())
			.andExpect(jsonPath("$.errors.vatRate").isNotEmpty());
		send(vendor, "/menu/items",
				"{\"name\": \"X\", \"price\": 1, \"vatRate\": 8, \"allergens\": [\"pollen\", \"gluten\"]}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("unknown_allergen"))
			.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("pollen")));
		send(vendor, "/menu/items",
				"{\"name\": \"X\", \"price\": 1, \"vatRate\": 8, \"foodType\": \"%s\"}".formatted(foodType(false)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("unknown_food_type"));
		send(vendor, "/menu/items", "{\"name\": \"X\", \"price\": 1, \"vatRate\": 8, \"categoryId\": \"%s\"}"
			.formatted(category(other, "Foreign"))).andExpect(status().isNotFound());
	}

	@Test
	void deletingAnItemHidesItAndCancelsItsOpenOffers() throws Exception {
		Panel vendor = vendorPanel(vendor().create());
		String id = item(vendor, "{\"name\": \"Lemoniada\", \"price\": 9, \"vatRate\": 8}");
		Instant now = clock.instant();
		String body = """
				{"menuItemId": "%s", "title": "%s", "offerPrice": 6, "startsAt": "%s", "endsAt": "%s"}""";
		String draft = read(send(vendor, "/offers", body.formatted(id, "Draft", now, now.plus(2, ChronoUnit.DAYS))),
				"$.id");
		String active = read(send(vendor, "/offers", body.formatted(id, "Active", now, now.plus(2, ChronoUnit.DAYS))),
				"$.id");
		send(vendor, "/offers/" + active + "/status", "{\"status\": \"ACTIVE\"}").andExpect(status().isOk());

		mvc.perform(bearer(delete(vendor.path("/menu/items/" + id)), vendor.token())).andExpect(status().isNoContent());
		mvc.perform(bearer(get(vendor.path("/menu/items/" + id)), vendor.token())).andExpect(status().isNotFound());
		mvc.perform(bearer(get(vendor.path("/menu/items")), vendor.token())).andExpect(jsonPath("$", hasSize(0)));
		mvc.perform(bearer(get(vendor.path("/offers/" + draft)), vendor.token()))
			.andExpect(jsonPath("$.status").value("CANCELLED"));
		mvc.perform(bearer(get(vendor.path("/offers/" + active)), vendor.token()))
			.andExpect(jsonPath("$.status").value("CANCELLED"));
	}

	// ------------------------------------------------------------------ admin, closed
	// vendor, allergens

	@Test
	void adminManagesAnyVendorsMenuAndAClosedVendorCannot() throws Exception {
		TestVendor closed = vendor().status("closed").create();
		Panel admin = adminPanel(closed);
		String cat = read(send(admin, "/menu/categories", "{\"name\": \"Desery\"}")
			.andExpect(jsonPath("$.updatedAt").isNotEmpty()), "$.id");
		String id = read(send(admin, "/menu/items", "{\"name\": \"Sernik\", \"price\": 12, \"vatRate\": 8}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.updatedAt").isNotEmpty()), "$.id");
		patchJson(admin, "/menu/items/" + id, "{\"available\": false}").andExpect(jsonPath("$.available").value(false));
		mvc.perform(bearer(get(admin.path("/menu/items/" + id)), admin.token())).andExpect(status().isOk());
		mvc.perform(bearer(get(admin.path("/menu/items")), admin.token())).andExpect(jsonPath("$", hasSize(1)));
		mvc.perform(bearer(get(admin.path("/menu/categories")), admin.token())).andExpect(jsonPath("$", hasSize(1)));
		patchJson(admin, "/menu/categories/" + cat, "{\"sortOrder\": 3}").andExpect(status().isOk());
		mvc.perform(bearer(get(admin.path("/menu/categories/" + cat)), admin.token()))
			.andExpect(jsonPath("$.sortOrder").value(3));
		mvc.perform(bearer(get(ADMIN + "/audit-logs").param("entityType", "menu_items").param("entityId", id),
				admin.token()))
			.andExpect(jsonPath("$.totalElements").value(2));

		Panel vendor = vendorPanel(closed);
		mvc.perform(bearer(get(vendor.path("/menu/items")), vendor.token())).andExpect(jsonPath("$", hasSize(1)));
		send(vendor, "/menu/items", "{\"name\": \"X\", \"price\": 1, \"vatRate\": 8}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("vendor_closed"));
		patchJson(vendor, "/menu/categories/" + cat, "{\"name\": \"X\"}").andExpect(status().isConflict());
		mvc.perform(bearer(delete(vendor.path("/menu/items/" + id)), vendor.token())).andExpect(status().isConflict());

		mvc.perform(bearer(delete(admin.path("/menu/items/" + id)), admin.token())).andExpect(status().isNoContent());
		mvc.perform(bearer(delete(admin.path("/menu/categories/" + cat)), admin.token()))
			.andExpect(status().isNoContent());
		mvc.perform(bearer(get(admin.path("/menu/categories/" + cat)), admin.token())).andExpect(status().isNotFound());
	}

	@Test
	void everyoneReadsTheFourteenEuAllergens() throws Exception {
		Tokens vendor = panelUser("VENDOR");
		mvc.perform(bearer(get(PARTNERS + "/allergens"), vendor.access()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(14)))
			.andExpect(jsonPath("$[0].code").value("gluten"))
			.andExpect(jsonPath("$[0].namePl").value("Zboża zawierające gluten"));
		mvc.perform(bearer(get(ADMIN + "/allergens"), panelUser("ADMIN").access()))
			.andExpect(jsonPath("$", hasSize(14)));
		mvc.perform(bearer(post(PARTNERS + "/allergens"), vendor.access())).andExpect(status().isMethodNotAllowed());
	}

}
