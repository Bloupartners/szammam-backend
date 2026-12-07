# Image of the API. Build:  docker compose build   (or: docker build -t szammam-backend .)
# Tests are not run here: they need Docker themselves (Testcontainers). Run ./mvnw verify before building.

# ---- build ---------------------------------------------------------------------------------------------------------
FROM eclipse-temurin:25-jdk@sha256:eb239215d8ac266fa3bee3a79b24274dcfb53ce7e762d24d2147685435b1aaec AS build
WORKDIR /src

# Dependencies first, so they stay cached while only the code changes.
COPY mvnw pom.xml lombok.config ./
COPY .mvn .mvn
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B dependency:go-offline

COPY src src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B package -DskipTests -Djacoco.skip=true \
    && java -Djarmode=tools -jar target/szammam-backend-*.jar extract --layers --launcher --destination /app

# ---- run -----------------------------------------------------------------------------------------------------------
FROM eclipse-temurin:25-jre@sha256:9d77fb5aea608a432ba5d27f56955e785b8f7f2f646672f702d1c662d4de556c
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app

# Spring Boot layers: libraries change least, the application code most.
COPY --from=build /app/dependencies/ ./
COPY --from=build /app/spring-boot-loader/ ./
COPY --from=build /app/snapshot-dependencies/ ./
COPY --from=build /app/application/ ./

USER app
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "org.springframework.boot.loader.launch.JarLauncher"]
