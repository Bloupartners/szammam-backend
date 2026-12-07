package com.szammam.api;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.szammam.AbstractApiTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Offers (docs/access-matrix.md, "Menu, stock and offers"), on both panels. */
class OffersApiTest extends AbstractApiTest {

	private String item(Panel panel) throws Exception {
		return read(mvc.perform(bearer(json(post(panel.path("/menu/items")), """
				{"name": "Lunch box", "price": 32, "vatRate": 8}"""), panel.token())).andExpect(status().isCreated()),
				"$.id");
	}

	private ResultActions create(Panel panel, String item, Instant starts, Instant ends) throws Exception {
		return mvc.perform(bearer(json(post(panel.path("/offers")), """
				{"menuItemId": "%s", "title": "Lunch deal", "description": "Until 15:00", "offerPrice": 25,
				 "quantityLimit": 30, "startsAt": "%s", "endsAt": "%s"}""".formatted(item, starts, ends)),
				panel.token()));
	}

	private ResultActions change(Panel panel, String id, String body) throws Exception {
		return mvc.perform(bearer(json(patch(panel.path("/offers/" + id)), body), panel.token()));
	}

	private ResultActions setStatus(Panel panel, String id, String target) throws Exception {
		return mvc.perform(bearer(json(post(panel.path("/offers/" + id + "/status")), """
				{"status": "%s"}""".formatted(target)), panel.token()));
	}

	private Instant now() {
		return clock.instant();
	}

	@Test
	void aDraftIsFullyEditableThenPublishedThenPartlyEditable() throws Exception {
		Panel vendor = vendorPanel(vendor().status("active").create());
		String lunch = item(vendor);
		String other = item(vendor);

		String id = read(create(vendor, lunch, now(), now().plus(Duration.ofDays(7))).andExpect(status().isCreated())
			.andExpect(header().exists("Location"))
			.andExpect(jsonPath("$.menuItemId").value(lunch))
			.andExpect(jsonPath("$.offerPrice").value(25.0))
			.andExpect(jsonPath("$.quantityLimit").value(30))
			.andExpect(jsonPath("$.quantitySold").value(0))
			.andExpect(jsonPath("$.status").value("DRAFT"))
			.andExpect(jsonPath("$.updatedAt").doesNotExist()), "$.id");

		change(vendor, id,
				"""
						{"menuItemId": "%s", "offerPrice": 22.5, "startsAt": "%s"}""".formatted(other,
						now().plus(Duration.ofHours(1))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.menuItemId").value(other))
			.andExpect(jsonPath("$.offerPrice").value(22.5));

		setStatus(vendor, id, "ACTIVE").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
		change(vendor, id,
				"""
						{"title": "Lunch deal XL", "description": "", "quantityLimit": 50, "endsAt": "%s"}"""
					.formatted(now().plus(Duration.ofDays(10))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("Lunch deal XL"))
			.andExpect(jsonPath("$.description").doesNotExist())
			.andExpect(jsonPath("$.quantityLimit").value(50));
		for (String locked : new String[] { "{\"offerPrice\": 1}", "{\"menuItemId\": \"%s\"}".formatted(lunch),
				"{\"startsAt\": \"%s\"}".formatted(now()) }) {
			change(vendor, id, locked).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("offer_locked"));
		}
		mvc.perform(bearer(delete(vendor.path("/offers/" + id)), vendor.token()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("offer_locked"));

		setStatus(vendor, id, "CANCELLED").andExpect(jsonPath("$.status").value("CANCELLED"));
		change(vendor, id, "{\"title\": \"Again\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("offer_closed"));
		setStatus(vendor, id, "ACTIVE").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("invalid_status_transition"));
	}

	@Test
	void periodsAndLimitsAreChecked() throws Exception {
		Panel vendor = vendorPanel(vendor().create());
		String lunch = item(vendor);
		create(vendor, lunch, now(), now()).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("invalid_period"));
		// The database stores microseconds: an end within the same microsecond is no
		// period.
		Instant start = now().truncatedTo(ChronoUnit.MICROS);
		create(vendor, lunch, start, start.plusNanos(500)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("invalid_period"));
		mvc.perform(bearer(json(post(vendor.path("/offers")), """
				{"menuItemId": "%s", "title": "", "offerPrice": -1, "quantityLimit": -2}""".formatted(lunch)),
				vendor.token()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.title").isNotEmpty())
			.andExpect(jsonPath("$.errors.offerPrice").isNotEmpty())
			.andExpect(jsonPath("$.errors.quantityLimit").isNotEmpty())
			.andExpect(jsonPath("$.errors.startsAt").isNotEmpty())
			.andExpect(jsonPath("$.errors.endsAt").isNotEmpty());

		String id = read(create(vendor, lunch, now(), now().plus(Duration.ofDays(1))), "$.id");
		change(vendor, id, "{\"endsAt\": \"%s\"}".formatted(now().minus(Duration.ofDays(1))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("invalid_period"));
		setStatus(vendor, id, "ACTIVE");
		jdbc.update("UPDATE offers SET quantity_sold = 12 WHERE id = ?::uuid", id);
		change(vendor, id, "{\"quantityLimit\": 11}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("limit_below_sold"));
		change(vendor, id, "{\"quantityLimit\": 0}") // 0 removes the limit
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.quantityLimit").doesNotExist());
		// an active offer's end can move, but not into the past
		change(vendor, id, "{\"endsAt\": \"%s\"}".formatted(now().minus(Duration.ofMinutes(1))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("invalid_period"));
	}

	@Test
	void anActiveOffersEndMayMoveButNotIntoThePastAndOnlyPublishOrCancelAreAsked() throws Exception {
		Panel vendor = vendorPanel(vendor().create());
		String id = read(create(vendor, item(vendor), now().minus(Duration.ofDays(2)), now().plus(Duration.ofDays(1))),
				"$.id");
		setStatus(vendor, id, "ACTIVE").andExpect(status().isOk());
		change(vendor, id, "{\"endsAt\": \"%s\"}".formatted(now().minus(Duration.ofHours(1))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("invalid_period"));
		for (String target : new String[] { "DRAFT", "EXPIRED", "SOLD_OUT", "ACTIVE" }) {
			setStatus(vendor, id, target).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("invalid_status_transition"));
		}
	}

	@Test
	void offersExpireAndSellOutOnTheirOwn() throws Exception {
		TestVendor owner = vendor().create();
		Panel vendor = vendorPanel(owner);
		String lunch = item(vendor);
		String expiring = read(create(vendor, lunch, now(), now().plus(Duration.ofHours(2))), "$.id");
		String selling = read(create(vendor, lunch, now(), now().plus(Duration.ofDays(5))), "$.id");
		String draft = read(create(vendor, lunch, now(), now().plus(Duration.ofHours(1))), "$.id");
		setStatus(vendor, expiring, "ACTIVE");
		setStatus(vendor, selling, "ACTIVE");
		jdbc.update("UPDATE offers SET quantity_sold = quantity_limit WHERE id = ?::uuid", selling);

		clock.advance(Duration.ofHours(3));
		vendor = vendorPanel(owner); // the access token (15 minutes) expired too
		mvc.perform(bearer(get(vendor.path("/offers/" + expiring)), vendor.token()))
			.andExpect(jsonPath("$.status").value("EXPIRED"));
		mvc.perform(bearer(get(vendor.path("/offers/" + selling)), vendor.token()))
			.andExpect(jsonPath("$.status").value("SOLD_OUT"));
		change(vendor, expiring, "{\"title\": \"X\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("offer_closed"));
		setStatus(vendor, selling, "CANCELLED").andExpect(status().isConflict());
		// a draft whose end has passed cannot be published
		setStatus(vendor, draft, "ACTIVE").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("invalid_status_transition"));

		mvc.perform(bearer(get(vendor.path("/offers")), vendor.token())).andExpect(jsonPath("$", hasSize(3)));
		mvc.perform(bearer(get(vendor.path("/offers")).param("status", "EXPIRED"), vendor.token()))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].id").value(expiring));
		mvc.perform(bearer(get(vendor.path("/offers")).param("status", "SOLD_OUT"), vendor.token()))
			.andExpect(jsonPath("$[0].id").value(selling));
	}

	private void expectOnly(Panel panel, String status, String... ids) throws Exception {
		var result = mvc.perform(bearer(get(panel.path("/offers")).param("status", status), panel.token()))
			.andExpect(jsonPath("$", hasSize(ids.length)));
		for (String id : ids) {
			result.andExpect(jsonPath("$[*].id", hasItem(id)));
		}
	}

	@Test
	void statusFilterIsExactAtTheEndInstantAndAtTheQuantityLimit() throws Exception {
		TestVendor owner = vendor().create();
		Panel vendor = vendorPanel(owner);
		String lunch = item(vendor);
		String ending = read(create(vendor, lunch, now(), now().plus(Duration.ofMinutes(10))), "$.id");
		String limited = read(create(vendor, lunch, now(), now().plus(Duration.ofDays(5))), "$.id");
		String draft = read(create(vendor, lunch, now(), now().plus(Duration.ofDays(5))), "$.id");
		String cancelled = read(create(vendor, lunch, now(), now().plus(Duration.ofDays(5))), "$.id");
		setStatus(vendor, ending, "ACTIVE");
		setStatus(vendor, limited, "ACTIVE");
		setStatus(vendor, cancelled, "CANCELLED");
		jdbc.update("UPDATE offers SET quantity_sold = quantity_limit - 1 WHERE id = ?::uuid", limited);

		clock.advance(Duration.ofMinutes(10).minusSeconds(5)); // just before the end (the
																// test clock keeps
																// running)
		vendor = vendorPanel(owner);
		expectOnly(vendor, "ACTIVE", ending, limited);
		expectOnly(vendor, "EXPIRED");
		expectOnly(vendor, "SOLD_OUT");
		expectOnly(vendor, "DRAFT", draft);
		expectOnly(vendor, "CANCELLED", cancelled);

		jdbc.update("UPDATE offers SET quantity_sold = quantity_limit WHERE id = ?::uuid", limited);
		clock.advance(Duration.ofSeconds(10)); // just after the end
		vendor = vendorPanel(owner);
		expectOnly(vendor, "ACTIVE");
		expectOnly(vendor, "EXPIRED", ending);
		expectOnly(vendor, "SOLD_OUT", limited);
	}

	@Test
	void onlyOwnLiveItemsAndDraftsCanBeDeleted() throws Exception {
		Panel vendor = vendorPanel(vendor().create());
		Panel other = vendorPanel(vendor().create());
		create(vendor, item(other), now(), now().plus(Duration.ofDays(1))).andExpect(status().isNotFound());
		String gone = item(vendor);
		mvc.perform(bearer(delete(vendor.path("/menu/items/" + gone)), vendor.token()));
		create(vendor, gone, now(), now().plus(Duration.ofDays(1))).andExpect(status().isNotFound());

		String draft = read(create(vendor, item(vendor), now(), now().plus(Duration.ofDays(1))), "$.id");
		String foreign = read(create(other, item(other), now(), now().plus(Duration.ofDays(1))), "$.id");
		mvc.perform(bearer(get(vendor.path("/offers/" + foreign)), vendor.token())).andExpect(status().isNotFound());
		mvc.perform(bearer(delete(vendor.path("/offers/" + draft)), vendor.token())).andExpect(status().isNoContent());
		mvc.perform(bearer(get(vendor.path("/offers/" + draft)), vendor.token())).andExpect(status().isNotFound());
	}

	@Test
	void adminManagesAnyVendorsOffersAndAClosedVendorCannot() throws Exception {
		TestVendor closed = vendor().status("closed").create();
		Panel admin = adminPanel(closed);
		String id = read(create(admin, item(admin), now(), now().plus(Duration.ofDays(1)))
			.andExpect(jsonPath("$.updatedAt").isNotEmpty()), "$.id");
		mvc.perform(bearer(get(admin.path("/offers")), admin.token()))
			.andExpect(jsonPath("$[0].updatedAt").isNotEmpty());
		change(admin, id, "{\"title\": \"Admin title\"}").andExpect(status().isOk());
		mvc.perform(
				bearer(get(ADMIN + "/audit-logs").param("entityType", "offers").param("entityId", id), admin.token()))
			.andExpect(jsonPath("$.totalElements").value(2));

		Panel vendor = vendorPanel(closed);
		mvc.perform(bearer(get(vendor.path("/offers/" + id)), vendor.token()))
			.andExpect(jsonPath("$.title").value("Admin title"));
		change(vendor, id, "{\"title\": \"X\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("vendor_closed"));
		setStatus(vendor, id, "ACTIVE").andExpect(status().isConflict());
		setStatus(admin, id, "ACTIVE").andExpect(status().isOk());
		setStatus(admin, id, "CANCELLED").andExpect(status().isOk());
		mvc.perform(bearer(get(admin.path("/offers/" + id)), admin.token()))
			.andExpect(jsonPath("$.status").value("CANCELLED"));
		String draft = read(create(admin, item(admin), now(), now().plus(Duration.ofDays(1))), "$.id");
		mvc.perform(bearer(delete(admin.path("/offers/" + draft)), admin.token())).andExpect(status().isNoContent());
	}

}
