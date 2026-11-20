package com.szammam.api.docs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;

/**
 * One OpenAPI document per API surface ({@code /v3/api-docs/mobile|partners|admin|landing}), so each client team (and
 * Postman) imports only its own API. Every operation needs the bearer token unless it is marked
 * {@code @SecurityRequirements()}; error responses are problem+json with the codes from {@link ApiErrors}.
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

    static final String BEARER = "bearerAuth";
    private static final String PROBLEM = "ApiProblem";

    /** HTTP status of every error code (see docs/api/README.md); "409 email_required" overrides per endpoint. */
    private static final Map<String, HttpStatus> STATUS_OF = Map.ofEntries(
            Map.entry("validation_failed", HttpStatus.BAD_REQUEST),
            Map.entry("malformed_request", HttpStatus.BAD_REQUEST),
            Map.entry("invalid_phone", HttpStatus.BAD_REQUEST),
            Map.entry("invalid_sort", HttpStatus.BAD_REQUEST),
            Map.entry("otp_invalid", HttpStatus.BAD_REQUEST),
            Map.entry("full_name_required", HttpStatus.BAD_REQUEST),
            Map.entry("weak_password", HttpStatus.BAD_REQUEST),
            Map.entry("invalid_current_password", HttpStatus.BAD_REQUEST),
            Map.entry("unknown_role", HttpStatus.BAD_REQUEST),
            Map.entry("email_required", HttpStatus.BAD_REQUEST),
            Map.entry("invalid_confirmation", HttpStatus.BAD_REQUEST),
            Map.entry("invalid_confirmation_token", HttpStatus.BAD_REQUEST),
            Map.entry("account_required", HttpStatus.BAD_REQUEST),
            Map.entry("fulfillment_required", HttpStatus.BAD_REQUEST),
            Map.entry("unknown_food_type", HttpStatus.BAD_REQUEST),
            Map.entry("coordinates_incomplete", HttpStatus.BAD_REQUEST),
            Map.entry("invalid_time_range", HttpStatus.BAD_REQUEST),
            Map.entry("invalid_date_range", HttpStatus.BAD_REQUEST),
            Map.entry("location_inactive", HttpStatus.BAD_REQUEST),
            Map.entry("vehicle_inactive", HttpStatus.BAD_REQUEST),
            Map.entry("location_in_use", HttpStatus.CONFLICT),
            Map.entry("vehicle_in_use", HttpStatus.CONFLICT),
            Map.entry("schedule_overlap", HttpStatus.CONFLICT),
            Map.entry("courier_exists", HttpStatus.CONFLICT),
            Map.entry("unknown_allergen", HttpStatus.BAD_REQUEST),
            Map.entry("invalid_period", HttpStatus.BAD_REQUEST),
            Map.entry("category_in_use", HttpStatus.CONFLICT),
            Map.entry("stock_below_committed", HttpStatus.CONFLICT),
            Map.entry("stock_in_use", HttpStatus.CONFLICT),
            Map.entry("offer_locked", HttpStatus.CONFLICT),
            Map.entry("offer_closed", HttpStatus.CONFLICT),
            Map.entry("limit_below_sold", HttpStatus.CONFLICT),
            Map.entry("reason_required", HttpStatus.BAD_REQUEST),
            Map.entry("invalid_range", HttpStatus.BAD_REQUEST),
            Map.entry("invalid_pickup_code", HttpStatus.BAD_REQUEST),
            Map.entry("courier_required", HttpStatus.CONFLICT),
            Map.entry("courier_inactive", HttpStatus.CONFLICT),
            Map.entry("not_a_delivery", HttpStatus.CONFLICT),
            Map.entry("not_a_pickup", HttpStatus.CONFLICT),
            Map.entry("account_not_active", HttpStatus.CONFLICT),
            Map.entry("no_vendor", HttpStatus.NOT_FOUND),
            Map.entry("vendor_exists", HttpStatus.CONFLICT),
            Map.entry("vendor_closed", HttpStatus.CONFLICT),
            Map.entry("vendor_not_closed", HttpStatus.CONFLICT),
            Map.entry("invalid_status_transition", HttpStatus.CONFLICT),
            Map.entry("tax_id_taken", HttpStatus.CONFLICT),
            Map.entry("code_taken", HttpStatus.CONFLICT),
            Map.entry("unauthorized", HttpStatus.UNAUTHORIZED),
            Map.entry("invalid_credentials", HttpStatus.UNAUTHORIZED),
            Map.entry("invalid_refresh_token", HttpStatus.UNAUTHORIZED),
            Map.entry("forbidden", HttpStatus.FORBIDDEN),
            Map.entry("field_read_only", HttpStatus.FORBIDDEN),
            Map.entry("not_a_partner", HttpStatus.FORBIDDEN),
            Map.entry("not_an_admin", HttpStatus.FORBIDDEN),
            Map.entry("user_blocked", HttpStatus.FORBIDDEN),
            Map.entry("user_not_active", HttpStatus.FORBIDDEN),
            Map.entry("owner_required", HttpStatus.FORBIDDEN),
            Map.entry("owner_protected", HttpStatus.FORBIDDEN),
            Map.entry("role_not_grantable", HttpStatus.FORBIDDEN),
            Map.entry("cannot_change_own_account", HttpStatus.FORBIDDEN),
            Map.entry("csrf_header_required", HttpStatus.FORBIDDEN),
            Map.entry("not_found", HttpStatus.NOT_FOUND),
            Map.entry("no_pending_change", HttpStatus.NOT_FOUND),
            Map.entry("phone_taken", HttpStatus.CONFLICT),
            Map.entry("email_taken", HttpStatus.CONFLICT),
            Map.entry("push_token_taken", HttpStatus.CONFLICT),
            Map.entry("data_conflict", HttpStatus.CONFLICT),
            Map.entry("otp_cooldown", HttpStatus.TOO_MANY_REQUESTS),
            Map.entry("otp_limit", HttpStatus.TOO_MANY_REQUESTS),
            Map.entry("otp_attempts_exceeded", HttpStatus.TOO_MANY_REQUESTS),
            Map.entry("too_many_attempts", HttpStatus.TOO_MANY_REQUESTS));

    private static final String COMMON = """

            Full guide (token model, limits, all error codes): docs/api/README.md in szammam-backend.

            **Access token**: `Authorization: Bearer <accessToken>`, valid 15 minutes. Refresh before it expires; \
            every refresh replaces the refresh token. Errors are `application/problem+json` with a stable `code`.
            """;

    private final String serverUrl;

    OpenApiConfig(@Value("${szammam.openapi.server-url:http://localhost:8080}") String serverUrl) {
        this.serverUrl = serverUrl;
    }

    @Bean
    GroupedOpenApi mobileApi() {
        return group("mobile", "Szammam Mobile API", """
                Android and iOS app, any active user. Sign in with an SMS code: `POST /auth/otp/request`, then \
                `POST /auth/otp/verify` (a new phone signs up; send `fullName`). Both tokens come in the body; keep \
                the refresh token in secure storage and send it to `POST /auth/refresh`.
                """);
    }

    @Bean
    GroupedOpenApi partnersApi() {
        return group("partners", "Szammam Partners Panel API", """
                partners.szammam.pl for vendors (VENDOR): each vendor manages their own business. Sign in with \
                `POST /auth/login` (phone or e-mail + password). The refresh token is the httpOnly `szammam_refresh` \
                cookie; `/auth/refresh` and `/auth/logout` also need the `X-Requested-With` header.
                """);
    }

    @Bean
    GroupedOpenApi adminApi() {
        return group("admin", "Szammam Admin Panel API", """
                admin.szammam.pl for ADMIN and OWNER: every user and vendor, roles, the audit log and approvals. \
                Sign in with `POST /auth/login` (phone or e-mail + password). The refresh token is the httpOnly \
                `szammam_refresh` cookie (path `/api/admin/v1/auth`); `/auth/refresh` and `/auth/logout` also need \
                the `X-Requested-With` header. `/profile-changes/approvals` is for the OWNER only.
                """);
    }

    @Bean
    GroupedOpenApi landingApi() {
        return group("landing", "Szammam Landing API", """
                szammam.pl: customer sign-up and sign-in by SMS code (same account as the mobile app), the link to \
                the partners panel and the e-mail confirmation page. The refresh token is the httpOnly \
                `szammam_refresh` cookie; `/auth/refresh` and `/auth/logout` also need the `X-Requested-With` header.
                """);
    }

    private GroupedOpenApi group(String name, String title, String description) {
        return GroupedOpenApi.builder()
                .group(name)
                .pathsToMatch("/api/" + name + "/v1/**")
                .addOpenApiCustomizer(openApi -> describe(openApi, title, description))
                .addOperationCustomizer(errorsAndSecurity())
                .build();
    }

    private void describe(OpenAPI openApi, String title, String description) {
        openApi.info(new Info().title(title).version("v1").description(description + COMMON));
        openApi.servers(List.of(new Server().url(serverUrl).description("API server")));
        Components components = openApi.getComponents() == null ? new Components() : openApi.getComponents();
        components.addSecuritySchemes(BEARER, new SecurityScheme()
                .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
                .description("Access token from sign-in or refresh (15 minutes)."));
        components.addSchemas(PROBLEM, problemSchema());
        openApi.components(components);
    }

    /** Bearer security unless marked public, and problem responses for the codes the endpoint can return. */
    private static OperationCustomizer errorsAndSecurity() {
        return (operation, handlerMethod) -> {
            boolean secured = operation.getSecurity() == null;
            if (secured) {
                operation.addSecurityItem(new SecurityRequirement().addList(BEARER));
            }
            Map<HttpStatus, List<String>> codes = new TreeMap<>();
            if (operation.getRequestBody() != null) {
                add(codes, "validation_failed", "malformed_request");
            }
            if (secured) {
                add(codes, "unauthorized", "forbidden");
            }
            ApiErrors declared = handlerMethod.getMethodAnnotation(ApiErrors.class);
            if (declared != null) {
                add(codes, declared.value());
            }
            codes.forEach((status, list) -> addProblem(operation, status, list));
            return operation;
        };
    }

    private static void add(Map<HttpStatus, List<String>> codes, String... entries) {
        for (String entry : entries) {
            String[] parts = entry.trim().split("\\s+");
            HttpStatus status = parts.length == 2 ? HttpStatus.valueOf(Integer.parseInt(parts[0])) : STATUS_OF.get(parts[0]);
            if (status == null) {
                throw new IllegalStateException("Unknown error code in @ApiErrors: " + entry);
            }
            String code = parts[parts.length - 1];
            List<String> list = codes.computeIfAbsent(status, key -> new ArrayList<>());
            if (!list.contains(code)) {
                list.add(code);
            }
        }
    }

    private static void addProblem(Operation operation, HttpStatus status, List<String> codes) {
        ApiResponses responses = operation.getResponses() == null ? new ApiResponses() : operation.getResponses();
        String key = String.valueOf(status.value());
        if (responses.containsKey(key) && responses.get(key).getContent() != null
                && responses.get(key).getContent().containsKey(MediaType.APPLICATION_PROBLEM_JSON_VALUE)) {
            return;
        }
        String description = status.getReasonPhrase() + ". `code`: "
                + String.join(", ", codes.stream().map(code -> "`" + code + "`").toList())
                + (status == HttpStatus.TOO_MANY_REQUESTS ? ". See the `Retry-After` header." : "");
        responses.addApiResponse(key, new ApiResponse()
                .description(description)
                .content(new Content().addMediaType(MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                        new io.swagger.v3.oas.models.media.MediaType()
                                .schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM)))));
        operation.setResponses(responses);
    }

    @SuppressWarnings("rawtypes")
    private static Schema problemSchema() {
        Map<String, Schema> properties = new LinkedHashMap<>();
        properties.put("type", new StringSchema().example("about:blank"));
        properties.put("title", new StringSchema().example("Conflict"));
        properties.put("status", new IntegerSchema().example(409));
        properties.put("detail", new StringSchema().example("Phone number is already registered"));
        properties.put("instance", new StringSchema().example("/api/partners/v1/users"));
        properties.put("code", new StringSchema().description("Stable error code; switch on this, not on detail")
                .example("phone_taken"));
        properties.put("errors", new ObjectSchema()
                .description("Only for validation_failed: field → message")
                .additionalProperties(new StringSchema()));
        return new ObjectSchema()
                .description("RFC 9457 problem details with a stable `code`.")
                .properties(properties)
                .required(Arrays.asList("title", "status"));
    }
}
