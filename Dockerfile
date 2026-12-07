# Image of the API. Build:  docker compose build   (or: docker build -t szammam-backend .)
# Tests are not run here: they need Docker themselves (Testcontainers). Run ./mvnw verify before building.

# ---- build ---------------------------------------------------------------------------------------------------------
FROM eclipse-temurin:25-jdk AS build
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
FROM eclipse-temurin:25-jre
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
