package com.szammam.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.szammam.AbstractApiTest;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * OpenAPI 3.1 documentation: one spec per surface at {@code /v3/api-docs/{mobile|partners|admin|landing}}, Swagger UI at
 * {@code /swagger-ui.html}, and the same specs committed in {@code docs/openapi/} for Postman. A change to the API
 * that is not reflected in the committed files fails here; regenerate them with {@code -Dopenapi.update=true}.
 */
class OpenApiDocsTest extends AbstractApiTest {

    private static final JsonMapper JSON = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    private ResultActions spec(String group) throws Exception {
        return mvc.perform(get("/v3/api-docs/" + group)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = { "mobile", "partners", "admin", "landing" })
    void eachSurfaceHasItsOwnSpecWithOnlyItsOwnPaths(String group) throws Exception {
        String base = "/api/" + group + "/v1/";
        spec(group)
                .andExpect(jsonPath("$.openapi").value(startsWith("3.1")))
                .andExpect(jsonPath("$.info.title").value(org.hamcrest.Matchers.containsStringIgnoringCase(group)))
                .andExpect(jsonPath("$.info.version").value("v1"))
                .andExpect(jsonPath("$.servers[0].url").value("http://localhost:8080"))
                .andExpect(jsonPath("$.paths.keys()", everyItem(startsWith(base))))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.bearerFormat").value("JWT"))
                .andExpect(jsonPath("$.components.schemas.ApiProblem.properties.code.type").value("string"));
    }

    @Test
    void mobileSpecDescribesSignInBodiesConstraintsAndSecurity() throws Exception {
        spec("mobile")
                .andExpect(jsonPath("$.paths['/api/mobile/v1/auth/otp/verify'].post.summary").isNotEmpty())
                .andExpect(jsonPath("$.paths['/api/mobile/v1/auth/otp/verify'].post.tags", hasItem("Auth")))
                .andExpect(jsonPath("$.paths['/api/mobile/v1/auth/otp/verify'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/mobile/v1/auth/otp/verify'].post.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/mobile/v1/auth/otp/verify'].post.responses['429']").exists())
                .andExpect(jsonPath("$.components.schemas.OtpRequest.properties.phoneNumber.maxLength").value(30))
                .andExpect(jsonPath("$.components.schemas.OtpRequest.required", hasItem("phoneNumber")))
                .andExpect(jsonPath("$.paths['/api/mobile/v1/me'].get.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/mobile/v1/me'].get.responses['401'].content['application/problem+json']")
                        .exists())
                .andExpect(jsonPath("$.paths['/api/mobile/v1/me'].patch.responses['202']").exists())
                .andExpect(jsonPath("$.components.schemas.CustomerUserView.properties.status").doesNotExist());
    }

    @Test
    void partnersSpecDescribesCookieRefreshAndTheVendorView() throws Exception {
        spec("partners")
                .andExpect(jsonPath("$.paths['/api/partners/v1/auth/refresh'].post.parameters[*].name",
                        containsInAnyOrder("szammam_refresh", "X-Requested-With")))
                .andExpect(jsonPath("$.paths['/api/partners/v1/auth/refresh'].post.parameters[?(@.name == 'X-Requested-With')].in")
                        .value(hasItem("header")))
                .andExpect(jsonPath("$.paths['/api/partners/v1/auth/refresh'].post.parameters[?(@.name == 'szammam_refresh')].in")
                        .value(hasItem("cookie")))
                .andExpect(jsonPath("$.paths['/api/partners/v1/users/me'].get.responses['200'].content['application/json'].schema['$ref']")
                        .value("#/components/schemas/VendorUserView"))
                .andExpect(jsonPath("$.paths['/api/partners/v1/users']").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/partners/v1/profile-changes/approvals']").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.VendorUserView.properties.status").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.AdminUserView").doesNotExist());
    }

    @Test
    void adminSpecDescribesUserManagementAndTheOwnerQueue() throws Exception {
        spec("admin")
                .andExpect(jsonPath("$.paths['/api/admin/v1/auth/login'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/admin/v1/auth/login'].post.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/api/admin/v1/auth/refresh'].post.parameters[*].name",
                        containsInAnyOrder("szammam_refresh", "X-Requested-With")))
                .andExpect(jsonPath("$.paths['/api/admin/v1/users/me'].get.responses['200'].content['application/json'].schema['$ref']")
                        .value("#/components/schemas/AdminUserView"))
                .andExpect(jsonPath("$.paths['/api/admin/v1/users'].get.parameters[*].name", hasItem("q")))
                .andExpect(jsonPath("$.paths['/api/admin/v1/users'].get.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/api/admin/v1/profile-changes/approvals'].get.description")
                        .value(org.hamcrest.Matchers.containsString("OWNER")))
                .andExpect(jsonPath("$.paths['/api/admin/v1/profile-changes/confirm']").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.AdminUserView.properties.status").exists());
    }

    @Test
    void landingSpecDocumentsThePartnersRedirect() throws Exception {
        spec("landing")
                .andExpect(jsonPath("$.paths['/api/landing/v1/partners'].get.responses['302']").exists())
                .andExpect(jsonPath("$.paths['/api/landing/v1/profile-changes/confirm'].post.security").isEmpty());
    }

    @Test
    void swaggerUiIsServed() throws Exception {
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs/swagger-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.urls[*].name", containsInAnyOrder("mobile", "partners", "admin", "landing")));
    }

    /** The files Postman imports must match the running API. */
    @ParameterizedTest
    @ValueSource(strings = { "mobile", "partners", "admin", "landing" })
    void committedSpecMatchesTheApi(String group) throws Exception {
        JsonNode generated = JSON.readTree(spec(group).andReturn().getResponse().getContentAsString());
        Path file = Path.of("docs", "openapi", group + ".json");
        if (Boolean.getBoolean("openapi.update")) {
            Files.createDirectories(file.getParent());
            Files.writeString(file, JSON.writeValueAsString(generated) + "\n");
        }
        assertThat(file).as("run ./mvnw test -Dtest=OpenApiDocsTest -Dopenapi.update=true").exists();
        assertThat(JSON.readTree(Files.readString(file))).as("docs/openapi/%s.json is out of date: run "
                + "./mvnw test -Dtest=OpenApiDocsTest -Dopenapi.update=true", group).isEqualTo(generated);
    }
}
