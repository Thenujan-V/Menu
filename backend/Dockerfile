# =============================================================
# QR Menu Backend — multi-stage Docker build
# Stage 1: build the fat JAR (JDK 21)
# Stage 2: minimal runtime (JRE 21), non-root, layered JAR
# =============================================================

# ---- Stage 1: build ----------------------------------------
FROM eclipse-temurin:21-jdk-jammy AS build

WORKDIR /workspace

# Copy the Maven wrapper and pom first so this layer is cached
# when only source code changes.
COPY mvnw mvnw
COPY .mvn .mvn
COPY pom.xml pom.xml

# Download dependencies (layer cache-friendly)
RUN ./mvnw -B -ntp dependency:go-offline -q

# Copy source and build, skipping tests (tests run in CI via Testcontainers)
COPY src src
RUN ./mvnw -B -ntp package -DskipTests

# Extract layered JAR for a leaner runtime image
RUN java -Djarmode=layertools -jar target/*.jar extract --destination target/extracted

# ---- Stage 2: runtime --------------------------------------
FROM eclipse-temurin:21-jre-jammy AS runtime

# Security: run as non-root
RUN groupadd --system --gid 1001 appgroup \
 && useradd --system --uid 1001 --gid appgroup --no-create-home appuser

WORKDIR /app

# Copy layered JAR layers in cache-optimal order
# (least-changed layers first)
COPY --from=build --chown=appuser:appgroup /workspace/target/extracted/dependencies ./
COPY --from=build --chown=appuser:appgroup /workspace/target/extracted/spring-boot-loader ./
COPY --from=build --chown=appuser:appgroup /workspace/target/extracted/snapshot-dependencies ./
COPY --from=build --chown=appuser:appgroup /workspace/target/extracted/application ./

# Volume for LOCAL file storage (D-17)
# In docker-compose the named volume app_media is mounted here.
RUN mkdir -p /var/app/media && chown appuser:appgroup /var/app/media
VOLUME ["/var/app/media"]

USER appuser

EXPOSE 8080

# Healthcheck hits the Spring Boot Actuator endpoint (AC7)
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD curl -sf http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "org.springframework.boot.loader.launch.JarLauncher"]
