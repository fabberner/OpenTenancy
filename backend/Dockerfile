# Backend image. Build context is the repository root (LICENSE and notices go into the image):
#   (cd backend && ./gradlew bootJar) && docker build -f backend/Dockerfile .
# The jar is built on the host first, because jOOQ code generation needs Docker (ADR-010). Java bytecode does not
# depend on the architecture, so the same jar goes into the amd64 and arm64 images (requirement 080, ADR-036).

FROM eclipse-temurin:25-jre-noble AS extract
WORKDIR /build
COPY backend/build/libs/app.jar app.jar
# Split the jar into layers so that dependency layers are reused across builds. Without the nested-jar launcher the
# application is on the class path, so the JVM finds its resolver provider (OutboundResolverProvider).
RUN java -Djarmode=tools -jar app.jar extract --layers --destination extracted

FROM eclipse-temurin:25-jre-noble
ARG APP_VERSION=0.0.0-dev
LABEL org.opencontainers.image.title="opentenancy-backend" \
      org.opencontainers.image.version="${APP_VERSION}" \
      org.opencontainers.image.licenses="AGPL-3.0-only" \
      org.opencontainers.image.source="https://github.com/fabberner/OpenTenancy"
RUN groupadd --system app && useradd --system --gid app --no-create-home app
# The first start of a self-hosted installation writes the invitation link here for setup.sh (requirement 081);
# a named volume takes over the owner.
RUN mkdir -p /run/ot-setup && chown app:app /run/ot-setup && chmod 0700 /run/ot-setup
WORKDIR /app
COPY LICENSE THIRD-PARTY-NOTICES.md /licenses/
COPY --from=extract /build/extracted/dependencies/ ./
COPY --from=extract /build/extracted/snapshot-dependencies/ ./
COPY --from=extract /build/extracted/application/ ./
# Security updates of the base image's packages (ADR-039).
RUN apt-get update && apt-get upgrade -y && rm -rf /var/lib/apt/lists/*
USER app
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Duser.timezone=UTC"
# No curl in the image; bash queries the health endpoint.
HEALTHCHECK --interval=10s --timeout=5s --start-period=60s --retries=10 CMD ["bash", "-c", "exec 3<>/dev/tcp/localhost/8080 && printf 'GET /actuator/health HTTP/1.1\\r\\nHost: localhost\\r\\nConnection: close\\r\\n\\r\\n' >&3 && grep -q '\"status\":\"UP\"' <&3"]
ENTRYPOINT ["java", "-jar", "app.jar"]
