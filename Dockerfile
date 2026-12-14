# Image of the API. Build:  docker compose build   (or: docker build -t szammam-backend .)
# Tests are not run here: they need Docker themselves (Testcontainers). Run ./mvnw verify before building.

# ---- build ---------------------------------------------------------------------------------------------------------
FROM eclipse-temurin:25-jdk@sha256:a3004be8af9de358fb952d3535a3c3475d16d32430b9dff29f91a6fb8f9c8677 AS build
WORKDIR /src

# Dependencies first, so they stay cached while only the code changes.
COPY mvnw pom.xml lombok.config ./
COPY .mvn .mvn
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B dependency:go-offline

COPY config config
COPY src src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B package -DskipTests -Djacoco.skip=true \
    && java -Djarmode=tools -jar target/szammam-backend-*.jar extract --layers --launcher --destination /app

# ---- run -----------------------------------------------------------------------------------------------------------
FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app

# Spring Boot layers: libraries change least, the application code most.
COPY --from=build /app/dependencies/ ./
COPY --from=build /app/spring-boot-loader/ ./
COPY --from=build /app/snapshot-dependencies/ ./
COPY --from=build /app/application/ ./

USER app
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s --start-period=60s --retries=3 \
    CMD ["bash", "-c", "exec 3<>/dev/tcp/localhost/8080 && printf 'GET /actuator/health HTTP/1.0\\r\\n\\r\\n' >&3 && grep -q UP <&3"]
# (The JRE image has no curl/wget, so bash's /dev/tcp sends the request, as in compose.yaml.)
# Extra JVM options (heap, GC, debug agent): set JAVA_TOOL_OPTIONS, e.g. -e JAVA_TOOL_OPTIONS="-Xss512k".
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "org.springframework.boot.loader.launch.JarLauncher"]
