# syntax=docker/dockerfile:1

# Build stage: Ubuntu-based JDK. Alpine's busybox wget could not resolve Maven Central when the
# wrapper downloads Maven (specs/006-despliegue-local/research.md R3).
FROM eclipse-temurin:21-jdk@sha256:c861c938f5ca89b5f2c22ac53d1dc270a1b029bace4fbccb6aa7966d569656d0 AS build
WORKDIR /src
COPY mvnw pom.xml ./
COPY .mvn/ .mvn/
# Dependencies in their own layer; no -q, a quiet go-offline once hung for over 20 minutes.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B dependency:go-offline
COPY src/main/ src/main/
# Tests, formatting and coverage run in CI, not in the image build.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B package -Dmaven.test.skip=true -Dspotless.check.skip=true -Djacoco.skip=true \
 && java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination /out

# Runtime JRE stage: a jlink-trimmed JRE keeps the image under 300 MB (research.md R1).
# Modules come from jdeps plus three it cannot see (research.md R1b):
#   jdk.management - used by micrometer-core, only detected by a per-jar analysis
#   jdk.crypto.ec  - SunEC provider, needed for TLS to Azure PostgreSQL (007*)
#   jdk.zipfs      - zip FileSystemProvider loaded via ServiceLoader (spring-core, aspectjweaver)
FROM eclipse-temurin:21-jdk-alpine@sha256:c07bb82e004a166b5d3d63b84ad70e2e822f228505e2e0c0b8dfdc2890d22f13 AS jre
COPY --from=build /out /out
RUN MODS=$(jdeps --ignore-missing-deps -q --recursive --multi-release 21 --print-module-deps \
      --class-path '/out/dependencies/BOOT-INF/lib/*' /out/application/BOOT-INF/classes) \
 && jlink --add-modules "$MODS,jdk.management,jdk.crypto.ec,jdk.zipfs" --strip-debug --no-man-pages \
      --no-header-files --compress=zip-6 --output /jre

FROM alpine:3.24@sha256:f59abe656b692d901e184be3445e084786602108599d2a51d229c0f5a48c71bf
RUN addgroup -S -g 10001 app && adduser -S -D -H -u 10001 -G app -s /sbin/nologin app
ENV JAVA_HOME=/opt/jre PATH=/opt/jre/bin:$PATH
COPY --from=jre /jre /opt/jre
WORKDIR /app
# Least to most frequently changing layers.
COPY --from=build /out/dependencies/ ./
COPY --from=build /out/spring-boot-loader/ ./
COPY --from=build /out/snapshot-dependencies/ ./
COPY --from=build /out/application/ ./
USER 10001:10001
EXPOSE 8080
# busybox wget; timeout above Hikari's 5 s connection wait so a down database reads as unhealthy,
# not as a probe timeout (research.md R2).
HEALTHCHECK --interval=10s --timeout=8s --start-period=60s --retries=3 \
  CMD wget -q -T 7 -O /dev/null http://127.0.0.1:8080/actuator/health/readiness || exit 1
# Exec form: the JVM is PID 1 and receives SIGTERM directly for the graceful shutdown.
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
