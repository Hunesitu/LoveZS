# Multi-stage build for the Spring Boot replacement of the Django backend.
#
# Build context is ./backend_spring (NOT the repository root) so the ~600MB
# ./data/media directory is never sent to the Docker daemon.
#
#   docker build -t lovezs/backend-spring:1.0.0 ./backend_spring
#
# On the Aliyun host, Maven Central may be slow; pass a mirror if needed:
#   docker build --build-arg MAVEN_MIRROR_URL=https://maven.aliyun.com/repository/public \
#                -t lovezs/backend-spring:1.0.0 ./backend_spring

# ---------------------------------------------------------------- build stage
FROM maven:3.9.9-eclipse-temurin-17 AS build

ARG MAVEN_MIRROR_URL=
WORKDIR /build

# Optional Maven mirror for build environments with slow Central access.
RUN if [ -n "$MAVEN_MIRROR_URL" ]; then \
      mkdir -p /root/.m2 && \
      printf '%s\n' \
        '<settings xmlns="http://maven.apache.org/SETTINGS/1.0.0">' \
        '  <mirrors>' \
        '    <mirror>' \
        '      <id>lovezs-mirror</id>' \
        "      <url>${MAVEN_MIRROR_URL}</url>" \
        '      <mirrorOf>central</mirrorOf>' \
        '    </mirror>' \
        '  </mirrors>' \
        '</settings>' > /root/.m2/settings.xml; \
    fi

# Cache the dependency layer separately from the source layer.
COPY pom.xml ./pom.xml
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q -DskipTests package \
    && cp target/lovezs-api-1.0.0.jar /lovezs-api.jar

# -------------------------------------------------------------- runtime stage
FROM eclipse-temurin:17-jre-jammy

ARG PIP_INDEX_URL=

# curl is used by the container healthcheck (nginx healthcheck hits /api/health/).
# python3 + Pillow + pillow-heif power HEIC/WebP derivative generation.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl ca-certificates tzdata python3 python3-pip \
    && if [ -n "$PIP_INDEX_URL" ]; then \
         pip3 install --no-cache-dir -i "$PIP_INDEX_URL" pillow pillow-heif; \
       else \
         pip3 install --no-cache-dir pillow pillow-heif; \
       fi \
    && python3 -c "from PIL import Image; import pillow_heif; pillow_heif.register_heif_opener()" \
    && rm -rf /var/lib/apt/lists/* /root/.cache/pip

ENV TZ=Asia/Shanghai \
    JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -Djava.security.egd=file:/dev/./urandom"

WORKDIR /app
COPY --from=build /lovezs-api.jar /app/app.jar
COPY scripts /app/scripts
RUN chmod +x /app/scripts/generate_derivatives.py \
    && mkdir -p /app/media/uploads /app/logs

# Keep running as root: the existing ./data/media bind mount was written by the
# Django container as root. Switching users here would make uploads fail with EACCES.
EXPOSE 8000

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=5 \
    CMD curl -fsS http://127.0.0.1:8000/api/health/ > /dev/null || exit 1

# The JVM reads JAVA_OPTS from the environment; no shell wrapper needed.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
