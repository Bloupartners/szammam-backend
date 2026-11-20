package com.szammam.api;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.szammam.AbstractApiTest;

/** The food type dictionary: ADMIN edits it in the admin panel, vendors read the active entries. */
class FoodTypesApiTest extends AbstractApiTest {

    private static String newCode() {
        return "t_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    @Test
    void adminCreatesAndEditsFoodTypesAndDeactivatesInsteadOfDeleting() throws Exception {
        Tokens admin = panelUser("ADMIN");
        String code = newCode();

        String id = read(mvc.perform(bearer(json(post(ADMIN + "/food-types"), """
                {"code": "%s", "nameEn": "Ramen", "namePl": "Ramen", "sortOrder": 15, "iconKey": "bowl"}"""
                .formatted(code)), admin.access()))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.nameEn").value("Ramen"))
                .andExpect(jsonPath("$.sortOrder").value(15))
                .andExpect(jsonPath("$.iconKey").value("bowl"))
                .andExpect(jsonPath("$.active").value(true)), "$.id");

        mvc.perform(bearer(json(patch(ADMIN + "/food-types/" + id), """
                {"namePl": "Zupa ramen", "active": false, "iconKey": ""}"""), admin.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.namePl").value("Zupa ramen"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.iconKey").doesNotExist());

        mvc.perform(bearer(json(patch(ADMIN + "/food-types/" + id), """
                {"nameEn": " Ramen bowls "}"""), admin.access()))
                .andExpect(jsonPath("$.nameEn").value("Ramen bowls"))
                .andExpect(jsonPath("$.namePl").value("Zupa ramen"));

        mvc.perform(bearer(get(ADMIN + "/food-types"), admin.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", hasItem(code)));
        mvc.perform(bearer(get(ADMIN + "/audit-logs").param("entityType", "food_types").param("entityId", id),
                admin.access()))
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void codesAreUniqueLowercaseAndFixed() throws Exception {
        Tokens admin = panelUser("ADMIN");
        String code = foodType(true);
        mvc.perform(bearer(json(post(ADMIN + "/food-types"), """
                {"code": "%s", "nameEn": "Dup", "namePl": "Dup"}""".formatted(code)), admin.access()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("code_taken"));
        mvc.perform(bearer(json(post(ADMIN + "/food-types"), """
                {"code": "Not Valid", "nameEn": "", "namePl": "X"}"""), admin.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.code").isNotEmpty())
                .andExpect(jsonPath("$.errors.nameEn").isNotEmpty());
        String id = String.valueOf(jdbc.queryForObject("SELECT id FROM food_types WHERE code = ?", Integer.class, code));
        mvc.perform(bearer(json(patch(ADMIN + "/food-types/" + id), """
                {"code": "renamed"}"""), admin.access()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("malformed_request"));
        mvc.perform(bearer(json(patch(ADMIN + "/food-types/32000"), "{}"), admin.access()))
                .andExpect(status().isNotFound());
    }

    @Test
    void vendorsReadOnlyTheActiveFoodTypes() throws Exception {
        String active = foodType(true);
        String inactive = foodType(false);
        Tokens vendor = panelUser("VENDOR");
        mvc.perform(bearer(get(PARTNERS + "/food-types"), vendor.access()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", hasItem(active)))
                .andExpect(jsonPath("$[*].code", not(hasItem(inactive))))
                .andExpect(jsonPath("$[0].active").doesNotExist());
        mvc.perform(bearer(json(post(PARTNERS + "/food-types"), """
                {"code": "%s", "nameEn": "X", "namePl": "X"}""".formatted(newCode())), vendor.access()))
                .andExpect(status().isMethodNotAllowed());
    }
}
