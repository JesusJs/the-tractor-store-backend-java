---

description: "Lista de tareas de 006 despliegue local"
---

# Tasks: Despliegue local con Docker (plan B de la 006\*)

**Input**: Documentos de diseño de `specs/006-despliegue-local/`

**Prerequisites**: plan.md, spec.md, research.md (R1–R10, R1b), data-model.md, contracts/
(error-413.md, demo-runtime.md), quickstart.md

**Tests**: SÍ para el código Java. La constitución III exige un test en rojo antes de cada código:
`SecurityHeadersFilterTest`, `RequestBodyLimitFilterTest`, `RequestLimitsIT` y
`ProdProfileWithoutDbUrlIT` van antes de su implementación y **deben fallar** primero. El
`Dockerfile`, `compose.yaml` y la configuración YAML no son código Java: se validan con los pasos
del [quickstart.md](quickstart.md) y con el smoke test.

**Organization**: por historia de usuario (P1 → P4). Antes va la fase de gobierno, que bloquea el
código: FR-024 (T001) y la ADR 0012 con la constitución 1.4.0 (T002). Están acordadas con el dueño
en la sesión del plan (spec, Clarifications).

## Format: `[ID] [P?] [Story] Description`

- **[P]**: se puede hacer en paralelo (ficheros distintos, sin dependencias pendientes)
- **[Story]**: historia a la que pertenece (US1, US2, US3, US4)
- Rutas relativas a la raíz del repo. Paquete raíz `com.tractorstore`:
  - `main/` = `src/main/java/com/tractorstore/`
  - `test/` = `src/test/java/com/tractorstore/`
  - `res/` = `src/main/resources/`
- Puerto local de PostgreSQL en el equipo del autor: `DB_PORT=55432` (el 5432 lo ocupa un
  PostgreSQL nativo).

---

## Phase 1: Setup y gobierno (bloquea todo el código)

**Purpose**: registrar la desviación, la ADR y el contrato antes de tocar código (CLAUDE.md:
"Cambios de principio o de arquitectura → `/adr` antes de tocar código"), y fijar la línea base.

- [X] T001 Registrar en `docs/requisitos.md` la desviación **temporal** (FR-024): nueva fila en la tabla "Desviaciones conscientes respecto a la guía" con Guía = "CD: push a main → deploy → smoke test (C5) y fecha de la fila 006\* (2026-12-02)"; Proyecto = "**Temporal**, pendiente de la respuesta del mentor en la [issue #8](https://github.com/JesusJs/the-tractor-store-backend-java/issues/8): plan B con demo local por `docker compose` (spec 006\* `despliegue-local`); la parte Azure (Terraform, ACR, Container Apps, OIDC, CD con smoke test) pasa a la 007\* `despliegue-azure` (fecha provisional 2026-12-15). Cuando el mentor responda, esta fila se actualiza con su decisión"; ADR = "0005 (sin cambios: se secuencia, no se sustituye)". En la viñeta de la línea "CI: formato → … CD: push a main → deploy → smoke test" añadir "**Desviación temporal** hasta la 007\* (ver la tabla de desviaciones)", con el mismo estilo que la viñeta 4 de Funcionales
- [X] T002 Ejecutar `/adr` para crear `docs/adr/0012-limite-cuerpo-nosniff-payload-too-large.md` (plantilla `docs/adr/0000-plantilla.md`). Debe decir: (a) el código 413 `PAYLOAD_TOO_LARGE` entra en el contrato (principio I; precedente ADR 0008); (b) `shared.infrastructure.web` admite `SecurityHeadersFilter` (`X-Content-Type-Options: nosniff`) y `RequestBodyLimitFilter` (cuerpo > 65 536 bytes → 413, antes de MVC y de CORS); (c) motivo: no hay *ingress* delante en la demo local (fila 006\*, research R7–R8); (d) alternativas: paquete raíz, Spring Security, propiedades de Tomcat (no existe ninguna que limite el cuerpo JSON ni *chunked*; research R7). En el mismo cambio: añadir "## Actualización 2026-12-04 (ADR 0012)" en `docs/adr/0009-modulo-shared-errores-web.md` y subir `.specify/memory/constitution.md` a **1.4.0** (MINOR). Eso supone añadir a la lista del principio II "las cabeceras de seguridad de respuesta (`SecurityHeadersFilter`) y el límite de tamaño del cuerpo de las peticiones (`RequestBodyLimitFilter`)", citar la ADR 0012 en "Cómo se comprueba", actualizar la línea de versión (`Last Amended: 2026-12-04`) y escribir un *Sync Impact Report* 1.4.0 al principio. **Parar y esperar la aprobación del dueño de la ADR** antes de seguir con T003
- [X] T003 Añadir a `docs/api-contract.md` §Error único la fila 413 exactamente como en `specs/006-despliegue-local/contracts/error-413.md` §"Fila para `docs/api-contract.md`" (FR-017), entre la fila 409 y la 500, y una viñeta: "`PAYLOAD_TOO_LARGE` se añadió en la [ADR 0012](adr/0012-limite-cuerpo-nosniff-payload-too-large.md); se responde antes de CORS, así que un `Origin` no permitido con un cuerpo > 64 KB recibe 413, no 403". Comprobar que `.claude/skills/api-contract/SKILL.md` no copia la tabla de errores (hoy no la copia); si la copiara, actualizarla también (depende de T002)
- [X] T004 Verificar la línea base: `DB_PORT=55432 docker compose up -d postgres` y `./mvnw verify` en verde en la rama `006-despliegue-local` antes de tocar código (anotar cualquier fallo previo en la descripción del PR; no se arregla aquí)

**Checkpoint**: ADR 0012 aprobada, constitución 1.4.0, contrato con la fila 413, línea base verde.

---

## Phase 2: Foundational

**Purpose**: no hay prerrequisitos técnicos compartidos entre historias. Las condiciones que
bloquean el código son las de la Phase 1. US1 y US3 pueden empezar en paralelo, igual que la IT de
US4 y su implementación (T021–T022).

---

## Phase 3: User Story 1 - Imagen de la aplicación (Priority: P1) 🎯 MVP

**Goal**: imagen construida sin Java ni Maven en el anfitrión, < 300 MB, no-root con UID fijo,
`HEALTHCHECK` de *readiness*, sin secretos y con la JVM como PID 1.

**Independent Test**: quickstart §1–§2 y `docker run` contra el `postgres` de `compose.yaml`
(T008): tamaño, `id -u` = 10001, `healthy`/`unhealthy`, PID 1 = `java`, apagado ordenado.

### Implementation for User Story 1

- [X] T005 [P] [US1] Crear `.dockerignore` como **lista de permitidos** (FR-005, research R4): primera línea `*` y después `!mvnw`, `!.mvn/`, `!pom.xml`, `!src/main/`; comentario en inglés al principio que explique que es una lista de permitidos para que ningún `.env`, `target/`, `.git/` ni fichero nuevo entre en el contexto
- [X] T006 [US1] Crear `Dockerfile` (comentarios en inglés, `# syntax=docker/dockerfile:1`) con tres etapas, según research R1, R1b, R2 y R3:
  - **`build`**: `FROM eclipse-temurin:21-jdk@sha256:c861c938f5ca89b5f2c22ac53d1dc270a1b029bace4fbccb6aa7966d569656d0 AS build`. Es Ubuntu y no Alpine, porque en Alpine el `wget` de busybox no resolvió Maven Central (R3). `WORKDIR /src`. `COPY mvnw pom.xml ./` + `COPY .mvn/ .mvn/`, y `RUN --mount=type=cache,target=/root/.m2 ./mvnw -B dependency:go-offline` (sin `-q`). `COPY src/main/ src/main/`, y `RUN --mount=type=cache,target=/root/.m2 ./mvnw -B package -Dmaven.test.skip=true -Dspotless.check.skip=true -Djacoco.skip=true && java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination /out`.
  - **`jre`**: `FROM eclipse-temurin:21-jdk-alpine@sha256:c07bb82e004a166b5d3d63b84ad70e2e822f228505e2e0c0b8dfdc2890d22f13 AS jre`. `COPY --from=build /out /out`. `RUN MODS=$(jdeps --ignore-missing-deps -q --recursive --multi-release 21 --print-module-deps --class-path '/out/dependencies/BOOT-INF/lib/*' /out/application/BOOT-INF/classes) && jlink --add-modules "$MODS,jdk.management,jdk.crypto.ec,jdk.zipfs" --strip-debug --no-man-pages --no-header-files --compress=zip-6 --output /jre`, con un comentario que diga por qué va cada módulo añadido a mano y remita a `specs/006-despliegue-local/research.md` R1b.
  - **final**: `FROM alpine:3.24@sha256:f59abe656b692d901e184be3445e084786602108599d2a51d229c0f5a48c71bf`. `RUN addgroup -S -g 10001 app && adduser -S -D -H -u 10001 -G app -s /sbin/nologin app`. `ENV JAVA_HOME=/opt/jre PATH=/opt/jre/bin:$PATH`. `COPY --from=jre /jre /opt/jre`. `WORKDIR /app`. Copiar desde `build`, en este orden, `/out/dependencies/`, `/out/spring-boot-loader/`, `/out/snapshot-dependencies/` y `/out/application/` a `./`. `USER 10001:10001`. `EXPOSE 8080`. `HEALTHCHECK --interval=10s --timeout=8s --start-period=60s --retries=3 CMD wget -q -T 7 -O /dev/null http://127.0.0.1:8080/actuator/health/readiness || exit 1`. `ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]` en forma *exec* (FR-002).
  - Ningún `ENV` ni `ARG` con credenciales.
- [X] T007 [US1] Validar quickstart §1–§2 (FR-003, FR-005, SC-003): `docker build -t tractor-store-backend:local .` sin Java/Maven del anfitrión, `docker image ls` < 300 MB en la columna `DISK USAGE`/`SIZE` (referencia: 246 MB), suma de capas de `docker history --human=false` < 300 MB (referencia: 141,5 MB). Con un `.env` y un `target/` presentes, `find` en la imagen sin resultados. Anotar ambas cifras reales para `docs/demo-local.md` (T028)
- [X] T008 [US1] Validar la imagen sola contra el `postgres` de compose (AS1.2, AS1.3, AS1.5): `docker run -d --name ts-check --network tractor-store-java_default -e SPRING_PROFILES_ACTIVE=prod -e DB_URL=jdbc:postgresql://postgres:5432/tractor -e DB_USER=tractor -e DB_PASSWORD=tractor tractor-store-backend:local`. Debe pasar a `healthy` (referencia: ~12 s). `docker exec ts-check id -u` → `10001`; `/proc/1/cmdline` empieza por `java`. Con `docker compose stop postgres` pasa a `unhealthy` (referencia: ~25 s) y vuelve a `healthy` al arrancarlo. `docker stop ts-check` → logs `Commencing graceful shutdown` y `Graceful shutdown complete`. Borrar el contenedor al acabar

**Checkpoint**: imagen medida y verificada sola; US1 entregable.

---

## Phase 4: User Story 2 - Demo con un solo comando (Priority: P2)

**Goal**: `docker compose --profile demo up -d --build` levanta `postgres` + `app` sana, publicada
solo en *loopback* (`127.0.0.1` y `::1`, puerto 5271), con apagado ordenado; el flujo `dev` no cambia.

**Independent Test**: quickstart §3, §5, §6 y §8.

### Implementation for User Story 2

- [X] T009 [P] [US2] En `res/application.yml` añadir (FR-013, research R6): `spring.task.execution.shutdown.await-termination: true` y `spring.task.execution.shutdown.await-termination-period: 10s` ("unos 10 s" de FR-013), y `spring.lifecycle.timeout-per-shutdown-phase: 10s`. Comentario en inglés: el listener asíncrono de `notifications` termina antes de salir, y `server.shutdown` **no** se añade porque `graceful` es el valor por defecto desde Boot 3.4 (cita: https://docs.spring.io/spring-boot/4.1/reference/web/graceful-shutdown.html) (FR-014)
- [X] T010 [US2] Añadir a `compose.yaml` el servicio `app` (comentarios en inglés, `postgres` sin cambios), según `specs/006-despliegue-local/contracts/demo-runtime.md` y data-model §2:
  - Construcción: `profiles: [demo]`, `build: .`, `image: tractor-store-backend:local`.
  - Arranque: `depends_on: postgres: condition: service_healthy` (FR-007).
  - `environment` (FR-008, FR-010):
    - `SPRING_PROFILES_ACTIVE: prod`
    - `DB_URL: jdbc:postgresql://postgres:5432/${DB_NAME:-tractor}`
    - `DB_USER: ${DB_USER:-tractor}`
    - `DB_PASSWORD: ${DB_PASSWORD:-tractor}`
    - `CORS_ALLOWED_ORIGINS: ${CORS_ALLOWED_ORIGINS:-http://localhost:4200}`
    - Sin `TRACTORSTORE_SESSION_SECURECOOKIE` (FR-011).
  - `ports` (FR-009): `"127.0.0.1:5271:8080"` y `"[::1]:5271:8080"`, con un comentario sobre el puerto fijo del front y sobre que en un anfitrión sin IPv6 en *loopback* hay que quitar la línea `[::1]`.
  - `stop_grace_period: 30s` (> 10 s + 10 s, FR-013).
  - Comentario: una sola réplica, porque `republish-outstanding-events-on-restart` solo es seguro con una (FR-012, I1). Sin `deploy.replicas`.
- [X] T011 [P] [US2] En `.env.example` añadir, comentada y con comentario en inglés, `# CORS_ALLOWED_ORIGINS=http://localhost:4200` (origen del front en la demo; FR-010)
- [X] T012 [US2] Validar quickstart §3, §6 y §8 (AS2.1–AS2.3, AS2.5, AS2.6, SC-008):
  - Sin `.env`, `DB_PORT=55432 docker compose --profile demo up -d --build` deja `app` en `healthy`.
  - `docker compose --profile demo ps` muestra solo `127.0.0.1:5271->8080/tcp` y `[::1]:5271->8080/tcp`.
  - `curl -v http://localhost:5271/actuator/health/readiness` conecta por `::1` y devuelve 200.
  - Confirmar un pedido y lanzar `docker compose --profile demo stop` de inmediato: en los logs, `Graceful shutdown complete` y `No publications outstanding!` antes de 30 s.
  - Tras `docker compose --profile demo down`, `docker compose up -d postgres` levanta solo `postgres`.
  - **Nunca** `down -v`: borraría el volumen `tractor-pgdata` del flujo `dev`.
- [X] T013 [US2] Validar quickstart §5 (AS2.4, SC-005): front sin cambios en `http://localhost:4200` contra la demo; completar un pedido hasta la página de gracias y comprobar en DevTools `ts_session` con `Secure` y `SameSite=Lax`. Si la cookie falla por `Secure` sobre `http://localhost`: añadir `TRACTORSTORE_SESSION_SECURECOOKIE: "false"` **solo** en el servicio `app` de `compose.yaml`, con un comentario que cite el fallo observado (FR-011, research R10), y anotarlo en `docs/demo-local.md`; nunca en `res/application-prod.yml`

**Checkpoint**: demo completa con el front; MVP (US1 + US2) listo para la presentación.

---

## Phase 5: User Story 3 - Robustez de las respuestas (Priority: P3)

**Goal**: `X-Content-Type-Options: nosniff` en toda respuesta y 413 `PAYLOAD_TOO_LARGE` con el
formato único para cuerpos > 65 536 bytes, con `Content-Length` o *chunked*, antes de MVC y de CORS.

**Independent Test**: `./mvnw verify` con `SecurityHeadersFilterTest`, `RequestBodyLimitFilterTest`
y `RequestLimitsIT` en verde; comprobación manual del quickstart §7.

### Tests for User Story 3 (primero, en rojo)

- [X] T014 [P] [US3] Crear `test/shared/infrastructure/web/SecurityHeadersFilterTest.java` (sin Spring, `MockHttpServletRequest`/`MockHttpServletResponse`/`MockFilterChain`, AssertJ): (1) tras `doFilter` la respuesta lleva `X-Content-Type-Options: nosniff`; (2) la cabecera ya está puesta **cuando** la cadena se ejecuta (una cadena que comprueba la cabecera dentro); (3) también si la cadena llama a `sendError(500)`. Debe fallar por no existir la clase
- [X] T015 [P] [US3] Crear `test/shared/infrastructure/web/RequestBodyLimitFilterTest.java` (sin Spring; `JsonMapper` de Jackson 3, `tools.jackson.databind.json.JsonMapper`; MDC con `TraceIdFilter.MDC_KEY` = `"abc123"` y respuesta con `X-Trace-Id: abc123`, como haría `TraceIdFilter`). Casos (data-model §4):
  1. `Content-Length` 65 536 → la cadena recibe **la misma** petición y el cuerpo no se ha leído.
  2. `Content-Length` 65 537 → 413, `Content-Type: application/json`, `Connection: close`, cuerpo `{"code":"PAYLOAD_TOO_LARGE","message":"Payload too large","traceId":"abc123"}` sin `details`, cadena **no** invocada y cuerpo no leído.
  3. `GET` con `Content-Length` 102 400 → 413.
  4. *Chunked* (`Transfer-Encoding: chunked`, `getContentLengthLong()` = −1 con una subclase de `MockHttpServletRequest`) de 65 537 bytes → 413 con el mismo cuerpo.
  5. *Chunked* de 65 536 bytes → la cadena recibe un *wrapper* cuyo `getInputStream()` y `getReader()` devuelven exactamente esos bytes y cuyo `getContentLength()` es 65 536.
  6. Sin cuerpo (sin `Content-Length` ni `Transfer-Encoding`) → la misma petición pasa intacta.

  Debe fallar por no existir la clase.
- [X] T016 [US3] Crear `test/shared/infrastructure/web/RequestLimitsIT.java` con el patrón de `CorsIT` (`@SpringBootTest(webEnvironment = RANDOM_PORT)`, `@Import(TestcontainersConfiguration.class)`, `@ActiveProfiles({"test", "dev"})`, `@LocalServerPort`). Usa `java.net.http.HttpClient` contra el Tomcat real: `BodyPublishers.ofByteArray` envía `Content-Length` y `BodyPublishers.ofInputStream` envía *chunked*. Casos (research R9, contracts/error-413.md):
  1. `nosniff` en `GET /api/v1/catalog/stores` (200), en `GET /api/v1/catalog/products/XX-99` (404 del contrato) y en `GET /actuator/health/readiness`. (**Enmienda, review 006 #5:** también el 403 de CORS, y cada caso afirma su status.)
  2. `POST /api/v1/orders` con `{}` relleno de espacios hasta 65 536 bytes exactos → status ≠ 413. (**Enmienda, review 006 #6:** el test afirma 400 `VALIDATION_ERROR`, con `Content-Length` y en *chunked*.)
  3. 65 537 bytes con `Content-Length` → 413, `code` `PAYLOAD_TOO_LARGE`, sin `details`, `traceId` = cabecera `X-Trace-Id`, `nosniff` presente.
  4. 65 537 bytes *chunked* → igual que el caso 3.
  5. `GET /api/v1/catalog/stores` con 102 400 bytes de cuerpo (`method("GET", …)`) → 413.
  6. `Origin: http://evil.example` y 102 400 bytes en `POST /api/v1/orders` → **413**, no 403 (orden fijado en research R7).
  7. Un `X-Trace-Id: trace-413` entrante válido se respeta en la cabecera y en `traceId`.

  Debe fallar (hoy: 400 en *chunked* y sin `nosniff`)

### Implementation for User Story 3

- [X] T017 [P] [US3] Crear `main/shared/infrastructure/web/SecurityHeadersFilter.java`: `@Component`, `@Order(Ordered.HIGHEST_PRECEDENCE + 1)`, `extends OncePerRequestFilter`, constantes `HEADER = "X-Content-Type-Options"` y `VALUE = "nosniff"`, `response.setHeader(...)` **antes** de `chain.doFilter` (FR-015, research R8). Javadoc en inglés con el estilo de `TraceIdFilter` que cite FR-015 y ADR 0012. Pasa T014
- [X] T018 [P] [US3] Crear `main/shared/infrastructure/web/RequestBodyLimitFilter.java` (FR-016, research R7):
  - Clase: `@Component`, `@Order(Ordered.HIGHEST_PRECEDENCE + 2)`, `extends OncePerRequestFilter`, `public static final int MAX_BODY_BYTES = 65_536`. Recibe el `JsonMapper` de Spring por constructor.
  - `Content-Length` conocido y mayor que el límite → 413 sin leer el cuerpo.
  - `Content-Length` conocido y dentro del límite → `chain.doFilter` con la misma petición.
  - Longitud desconocida con `Transfer-Encoding` que contiene `chunked` → leer como mucho `MAX_BODY_BYTES + 1` bytes. Si se alcanza → 413; si no → `chain.doFilter` con un `HttpServletRequestWrapper` privado que sirve esos bytes en `getInputStream()` (`ServletInputStream` sobre `ByteArrayInputStream`), `getReader()` (con el *charset* de la petición o UTF-8), `getContentLength()` y `getContentLengthLong()`.
  - Sin cuerpo → pasa intacta.
  - La respuesta 413 usa status 413, `Content-Type: application/json`, `Connection: close` y el cuerpo `new ApiError("PAYLOAD_TOO_LARGE", "Payload too large", null, MDC.get(TraceIdFilter.MDC_KEY))` escrito con el `JsonMapper`.
  - Javadoc en inglés: cita FR-016, ADR 0012 y que el filtro corre antes que CORS (MVC).

  Pasa T015 y, con T017, T016
- [X] T019 [US3] Actualizar el javadoc de `main/shared/package-info.java` para que incluya las cabeceras de seguridad y el límite de cuerpo y cite la ADR 0012 junto a 0009 y 0011
- [X] T020 [US3] `./mvnw test` (incluye `ModularityTests` y `HexagonalArchitectureTests`) y `./mvnw verify` en verde. Comprobación manual del quickstart §7 (`curl` *chunked* de 70 000 bytes contra la demo → `HTTP/1.1 413` con `nosniff` y `PAYLOAD_TOO_LARGE`) tras reconstruir la imagen con `docker compose --profile demo up -d --build`

**Checkpoint**: P3 completa y probada con Tomcat real.

---

## Phase 6: User Story 4 - Pruebas del despliegue (Priority: P4)

**Goal**: `prod` sin `DB_URL` no arranca y nombra la variable; smoke test de punta a punta; el CI
construye la imagen y vigila el tamaño.

**Independent Test**: `./mvnw verify` con `ProdProfileWithoutDbUrlIT` en verde;
`scripts/smoke-test.sh` sale 0 contra la demo y ≠ 0 contra una URL sin servidor (quickstart §4);
el paso **Image** del CI en verde en el PR.

### Tests for User Story 4 (primero, en rojo)

- [X] T021 [P] [US4] Crear `test/ProdProfileWithoutDbUrlIT.java` al estilo de `StartupFailFastIT` (sin Testcontainers; research R9):
  - `SpringApplicationBuilder(TractorStoreApplication.class)` con perfil `prod`.
  - Un `StandardEnvironment` cuyas fuentes **no** incluyan las variables de entorno del sistema (subclase que sobrescribe `customizePropertySources` y solo añade las propiedades del sistema). Así el test es determinista aunque el desarrollador exporte `DB_URL`. Verificar con la skill `spring-boot-4-notes` cómo se pasa el entorno al builder en Boot 4.1.
  - Argumentos `--DB_USER=nobody --DB_PASSWORD=nothing --server.port=0`.
  - Aserción: `assertThatThrownBy(...)`, y alguna causa de la cadena tiene un mensaje que contiene `DB_URL`.

  Hoy debe fallar: la causa medida es `'url' must start with "jdbc"` (AS4.5)

### Implementation for User Story 4

- [X] T022 [US4] Crear `main/ProdEnvironmentConfiguration.java` (paquete raíz, fuera de todo módulo; research R9. **Enmienda, review 006 #1 y #9:** se movió a `shared.infrastructure.config` (ADR 0012, punto 5) y también rechaza una variable en blanco): `@Configuration(proxyBeanMethods = false)`, `@Profile("prod")`, con un `@Bean static BeanFactoryPostProcessor`. Ese *bean* recibe el `Environment` y llama a `environment.resolveRequiredPlaceholders("${" + name + "}")` para `DB_URL`, `DB_USER` y `DB_PASSWORD`, en ese orden, antes de que se cree ningún *bean*. El fallo es `IllegalArgumentException: Could not resolve placeholder 'DB_URL' …`. Javadoc en inglés que cite FR-019 y la review 001 #11. Pasa T021; `ModularityTests` sigue en verde
- [X] T023 [US4] Crear `scripts/smoke-test.sh` (ejecutable, `#!/usr/bin/env bash`, `set -euo pipefail`, comentarios en inglés con el estilo de `scripts/reset-demo-stock.sh`) según `specs/006-despliegue-local/contracts/demo-runtime.md` §smoke-test (FR-020):
  - Configuración: `BASE_URL="${BASE_URL:-http://localhost:5271}"`; exigir `curl` y `jq`.
  - Función `step <nombre>` que imprime el paso; en el primer fallo, `FAILED: <paso> (<motivo>)` en *stderr* y `exit 1`. Todas las llamadas con `curl -sS --max-time 5`.
  - Pasos en orden:
    1. `readiness`: `.status == "UP"`.
    2. `catalog`: `GET /api/v1/catalog/stores`; toma `.[0].id`.
    3. `stock`: `GET /api/v1/inventory/CL-01-GR`; `.stock > 0`.
    4. `session`: `GET /api/v1/cart`; extrae `ts_session` del `Set-Cookie` y exige `Secure`.
    5. `order`: `POST /api/v1/orders` con `-H "Cookie: ts_session=…"` y el cuerpo con la forma de `specs/004-inventario-pedidos/contracts/orders-api.md` §Petición (`firstName`, `lastName`, la `storeId` del paso 2, `extraPickups` vacío, un `items[]` con `productId` `CL-01`, `variantId` `CL-01-GR`, `quantity` 1 y el resto de campos de ese ejemplo). Exige 201 y cabecera `Location`; si llega 409 `OUT_OF_STOCK`, el mensaje indica `scripts/reset-demo-stock.sh`.
    6. `receipt`: `GET /api/v1/orders/{id}` con la misma cookie → 200 y mismo `id`.
  - Al final, `OK` y `exit 0`.
  - No usar el *jar* de cookies de `curl` (research R9).
- [X] T024 [US4] Validar quickstart §4 (AS4.1–AS4.4, SC-001, SC-002): con la demo en marcha, `time scripts/smoke-test.sh` → 6 pasos OK, salida 0, < 10 s; `BASE_URL=http://127.0.0.1:5999 scripts/smoke-test.sh` → salida ≠ 0 con `FAILED: readiness`; con el stock agotado (o simulando un SKU a 0), el mensaje cita `reset-demo-stock.sh`
- [X] T025 [US4] Añadir a `.github/workflows/ci.yml`, en el job `build` y justo después de `Package`, el paso `- name: Image` (FR-021, research R9):
  - `timeout-minutes: 10`.
  - `docker build -t tractor-store-backend:ci .`.
  - Suma de capas con `docker history --human=false --format '{{.Size}}' tractor-store-backend:ci | awk '{s+=$1} END {print s}'`. El paso falla con un mensaje claro si es ≥ 300 000 000.
  - Imprimir también `docker image ls tractor-store-backend:ci`.
  - Sin `push` ni *login* (eso es de la 007\*).
  - No crear un job nuevo: el check obligatorio del *ruleset* se llama `build`.

**Checkpoint**: las cuatro historias completas y verificadas.

---

## Phase 7: Polish & Cross-Cutting Concerns

- [X] T026 [P] Actualizar `docs/backlog.md` (FR-022, FR-023):
  - Fila 006\*: renombrar a `despliegue-local` (plan B, esta spec, [issue #8](https://github.com/JesusJs/the-tractor-store-backend-java/issues/8)). Su contenido pasa a: imagen, demo con compose, `nosniff` y límite de 64 KB trasladados del *ingress* a la app, IT de `prod` sin `DB_URL` y smoke test. Lo de Azure se mueve a la 007\*.
  - Fila **007\*** `despliegue-azure` (creada al aprobar la ADR 0012, 2026-12-04, con la condición del límite del *ingress* ≥ 64 KB; comprobar que contiene):
    - Terraform, ACR, Container Apps, PostgreSQL Flexible, Log Analytics, OIDC y URL pública.
    - CD con smoke test en Azure.
    - Límite de frecuencia de `POST /orders`.
    - Comprobación de alcance solo por el *ingress*, anotada en la ADR 0005 (review 001 #20).
    - Mismo origen o `SameSite=None; Secure` (A04).
    - `republish-outstanding-events-on-restart` con varias réplicas (R13 de la 004).
    - Sin fecha comprometida: condicionada a ir a por el «Aprobado» (decisión del mentor en la issue #8; spec, Clarifications 2026-12-04).
  - Nota del asterisco: 009 y 010 pasarían a 008\* y 009\*.
  - En la fila 010, añadir Dependabot `docker` para los *digests* del `Dockerfile` (plan, Riesgos).
  - Actualizar la línea "Imprescindible para la demo" con el nombre nuevo de la 006\*.
- [X] T027 [P] Revisar que `docs/requisitos.md` (T001) y `docs/backlog.md` (T026) no se contradicen. La decisión del mentor (enlace al comentario de la issue #8) y la condición de la 007\* («Aprobado», sin fecha) deben coincidir en ambos.
- [X] T028 Crear `docs/demo-local.md` (FR-025, español; el tiempo real del paso Image se anota tras el primer run del CI del PR). Contenido:
  - Requisitos: Docker y Compose v2, `curl` y `jq`.
  - Cómo arrancar: `docker compose --profile demo up -d --build`, con `DB_PORT` si el 5432 está ocupado.
  - Cómo comprobar: `scripts/smoke-test.sh`.
  - Cómo restaurar stock: `scripts/reset-demo-stock.sh`.
  - Cómo parar: `stop` o `down`, nunca `down -v`.
  - Puertos: 5271 en `127.0.0.1` y `::1`; el 8080 del anfitrión no se usa. Qué hacer en un anfitrión sin IPv6 en *loopback*.
  - Que `forward-headers-strategy: framework` sin proxy delante solo es aceptable porque la app se publica en *loopback* (FR-009, R10).
  - Que el *graceful shutdown* web viene activo por defecto en Boot 4.1, con la URL de la fuente (FR-014), y la espera de 10 s del ejecutor.
  - Tamaño real de la imagen (T007) y tiempo real del paso Image en el primer run del CI del PR (estimación del plan: +1,5 a 3 min).
  - Cookie `Secure` sobre `http://localhost`: el resultado de T013.
  - Enlace a `specs/006-despliegue-local/quickstart.md`.
- [X] T029 `./mvnw spotless:apply`, `./mvnw verify` en verde y cobertura de JaCoCo del código nuevo (`SecurityHeadersFilter`, `RequestBodyLimitFilter`, `ProdEnvironmentConfiguration`) ≥ 80 % en `target/site/jacoco/index.html` (Quality Gate Sonar way, ADR 0010; SC-004)
- [X] T030 Escaneo de secretos local antes del PR (SC-007): `docker run --rm -v "$PWD":/repo zricethezav/gitleaks:v8.30.1 git --redact --exit-code 1 /repo`. Debe dar 0 hallazgos. Comprobar además, con `docker inspect tractor-store-backend:local`, que la imagen no tiene `Env` con credenciales
- [X] T031 Pasada completa del quickstart §1–§8 desde un estado sin contenedores del proyecto (`docker compose --profile demo down`, **sin** `-v`) y marcar en `specs/006-despliegue-local/checklists/requirements.md` lo que corresponda; cualquier desviación se anota en `docs/demo-local.md`

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1 (gobierno)**: T001 → T002 (**aprobación del dueño**) → T003; T004 en cualquier momento antes de la primera tarea de código. Bloquea todo el código (T005 en adelante).
- **US1 (Phase 3)**: tras la Phase 1. Es base de US2 (la demo construye esta imagen).
- **US2 (Phase 4)**: depende de US1 (T006). T009 y T011 no dependen de US1 y pueden adelantarse.
- **US3 (Phase 5)**: tras la Phase 1 (necesita la ADR 0012 y la fila del contrato); independiente de US1/US2 salvo la comprobación manual de T020, que usa la demo.
- **US4 (Phase 6)**: T021–T022 solo dependen de la Phase 1. T023–T024 dependen de US2 (demo en marcha). T025 depende de T006 (Dockerfile).
- **Polish (Phase 7)**: T026–T027 se pueden hacer en cualquier momento tras T001. T028 necesita las cifras de T007, T013 y del CI del PR. T029–T031 al final.

### Within Each User Story

- Tests en rojo antes de la implementación: T014/T015/T016 → T017/T018; T021 → T022.
- `.dockerignore` (T005) antes de la primera construcción (T007), para que el contexto ya excluya secretos.

### Parallel Opportunities

- T005 (US1), T014 + T015 (US3) y T021 (US4) a la vez, tras la Phase 1.
- T009 y T011 (US2) en paralelo con la construcción de la imagen (T006–T008).
- T017 en paralelo con T018 (ficheros distintos).
- T026 y T027 en paralelo con cualquier fase de código.

### Parallel Example: tras la Phase 1

```text
Task: "T005 [US1] .dockerignore por lista de permitidos"
Task: "T014 [US3] SecurityHeadersFilterTest en rojo"
Task: "T015 [US3] RequestBodyLimitFilterTest en rojo"
Task: "T021 [US4] ProdProfileWithoutDbUrlIT en rojo"
```

### Parallel Example: User Story 3

```text
Task: "T017 [US3] SecurityHeadersFilter (HIGHEST_PRECEDENCE + 1)"
Task: "T018 [US3] RequestBodyLimitFilter (HIGHEST_PRECEDENCE + 2)"
```

---

## Implementation Strategy

### MVP primero (plan B de la presentación)

1. Phase 1 completa: FR-024, ADR 0012 aprobada, contrato y línea base.
2. US1 (imagen) → validar T007–T008.
3. US2 (demo) → validar T012–T013 con el front. **Con esto la demo de la presentación funciona.**
4. Parar y validar: quickstart §3, §5, §6 y §8.

### Entrega incremental

1. Phase 1 → US1 → US2: demo lista (MVP).
2. US3: `nosniff` y 413 antes de MVC, con `RequestLimitsIT`.
3. US4: IT de `prod`, smoke test y paso Image en CI.
4. Polish: backlog, documento de la demo, cobertura, secretos y pasada final.

Si el tiempo aprieta, US3 y US4 (salvo el smoke test T023–T024, que es la comprobación rápida de
la demo) son lo que se recorta primero. Cualquier recorte se anota en `docs/backlog.md` con
número de spec y fecha (regla de trabajo de CLAUDE.md).

---

## Notes

- Commits en inglés (Conventional Commits), sin `Co-Authored-By`. Antes de cada commit:
  `git diff --cached --stat` y comprobar que coincide con el mensaje.
- Los scripts de edición empiezan con `set -euo pipefail` o fallan si un reemplazo no encuentra
  el texto (CLAUDE.md).
- El paso Image del CI no es un cambio de infraestructura de los que exigen confirmación
  (*ruleset*, secretos, Terraform, Azure); el *ruleset* no se toca.
- Cifras de referencia (prototipo del 2026-12-03, research): imagen 246 MB `DISK USAGE` y 141,5 MB
  de suma de capas; `healthy` en ~12 s; `unhealthy` ~25 s tras parar la BD; build en frío ≈ 70 s
  en local.
