# syntax=docker/dockerfile:1

# ---- Build: compile the Spring Boot jar (tests run separately via ./gradlew test) ----
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace
COPY gradlew settings.gradle.kts ./
COPY gradle gradle
COPY backend/build.gradle.kts backend/
# Dependency layer: re-downloaded only when the build script changes.
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew && ./gradlew :backend:dependencies --no-daemon -q > /dev/null
COPY backend/src backend/src
RUN ./gradlew :backend:bootJar --no-daemon -x test -q

# ---- Extract: split the jar into layers so code changes do not invalidate dependency layers ----
FROM eclipse-temurin:21-jre-alpine AS extract
WORKDIR /extract
COPY --from=build /workspace/backend/build/libs/*.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination layers

# ---- Runtime: JRE only, non-root, bounded memory, logs to stdout ----
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S -G app -H -s /sbin/nologin app
WORKDIR /app
COPY --from=extract /extract/layers/dependencies/ ./
COPY --from=extract /extract/layers/spring-boot-loader/ ./
COPY --from=extract /extract/layers/snapshot-dependencies/ ./
COPY --from=extract /extract/layers/application/ ./
USER app
# Heap is half of the container limit; metaspace, code cache and direct buffers are capped so the
# whole process fits the limit (measured under load: see the README load test section);
# the JVM exits on OOM so the orchestrator restarts it instead of limping along.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=48m -XX:MaxDirectMemorySize=32m -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s --start-period=60s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/actuator/health/liveness > /dev/null || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
