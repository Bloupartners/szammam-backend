# REST API tests: RestAssured (default) or Karate

## Choose
- RestAssured: team writes Java/Kotlin, tests live next to code, reuses DTOs. Default.
- Karate: Gherkin-style `.feature` files map 1:1 to the spec's Gherkin scenarios; good for QA-authored suites.

## RestAssured pattern (JUnit 5, `*IT` classes)
```java
@Test
void createOrder_validPayload_returns201() {
  given().spec(reqSpec).body(validOrder())
  .when().post("/orders")
  .then().statusCode(201)
         .body(matchesJsonSchemaInClasspath("schemas/order.json"))
         .body("status", equalTo("NEW"));
}
```
- Shared `RequestSpecification` (base URI, auth, content type); no hard-coded hosts.
- Validate response against the OpenAPI schema (`openapi-validator` filter) – this is the contract test.
- Error cases assert `application/problem+json` fields, not just the code.
- Independent tests: create own data via API/fixtures; no ordering.

## Karate pattern
```gherkin
Scenario: AC-1 create order
  Given path 'orders'
  And request { sku: 'A1', qty: 2 }
  When method post
  Then status 201
  And match response == { id: '#uuid', status: 'NEW' }
```
Run: `./mvnw -q -B verify -Dkarate.options="--tags ~@ignore"`; JUnit XML in `target/karate-reports/*.xml`.

## Conventions
Tag cases with AC id (`@AC-1`). Output junit glob for run_tests.py: `target/failsafe-reports/TEST-*.xml`.
