# Implementation Plan: Despliegue local con Docker (plan B de la 006\*)

**Branch**: `006-despliegue-local` | **Date**: 2026-12-03 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/006-despliegue-local/spec.md` + indicaciones del
`/speckit-plan`: medir antes de decidir (tamaño real de cada base, opción de `HEALTHCHECK`);
verificar con la skill `spring-boot-4-notes` el *graceful shutdown* y el límite de 65 536 bytes con
413 `PAYLOAD_TOO_LARGE` antes de MVC (incluido *chunked*); decidir el puerto 5271 y `localhost`
(`::1`); primera tarea de implementación: FR-024 en `docs/requisitos.md`; Constitution Check v1.3.0.
Ajustes del dueño tras la primera versión (2026-12-03): ADR 0012 + constitución 1.4.0 como T002 y
corrección del supuesto de la spec; comprobación de variables de `prod`; paso Image en CI con su
coste; publicación en las dos *loopback*; módulos de `jlink` justificados (research R1b).

## Summary

Una imagen de la aplicación pequeña y segura, una demo con un solo comando y dos endurecimientos de
la app que antes iban en el *ingress* de Azure. Todo medido con prototipos reales
([research.md](research.md)).

- **P1 imagen**: `Dockerfile` de tres etapas. `build` compila con el Maven wrapper sobre
  `eclipse-temurin:21-jdk` (Ubuntu: en Alpine el `wget` de busybox no resolvió Maven Central en
  Docker Desktop, medido) y extrae el jar por capas. `jre` construye sobre
  `eclipse-temurin:21-jdk-alpine` un JRE mínimo con `jdeps --recursive` + `jlink` y tres módulos añadidos a mano (R1b). La final es `alpine:3.24` con usuario `10001`,
  `ENTRYPOINT` *exec* y `HEALTHCHECK` con el `wget` de busybox. **Medido: 141,5 MB de suma de
  capas y 246 MB de `DISK USAGE`**, la única de cuatro bases que queda < 300 MB con cualquier
  almacén de imágenes (R1, R2). `.dockerignore` por lista de permitidos (R4).
- **P2 demo**: servicio `app` con perfil `demo` en `compose.yaml`. Arranca tras el `healthcheck` de
  `postgres`, con perfil Spring `prod` y configuración solo por entorno (valores públicos de
  `.env.example` por defecto). Se publica solo en *loopback*, `127.0.0.1:5271:8080` y
  `[::1]:5271:8080`, para que `localhost` llegue aunque resuelva a `::1`, con una réplica y
  `stop_grace_period: 30s`. El *graceful shutdown* web ya viene activo en Boot 4.1 (verificado en
  la doc y en el log); se añade la espera del ejecutor asíncrono, 10 s (R5, R6).
- **P3 robustez**: dos filtros de servlet en `shared.infrastructure.web`. `SecurityHeadersFilter`
  pone `nosniff` en toda respuesta. `RequestBodyLimitFilter` responde 413 `PAYLOAD_TOO_LARGE` con
  el formato único **antes de MVC y de CORS**, con `Content-Length` sin leer el cuerpo y en
  *chunked* leyendo como mucho 65 537 bytes (R7, R8). Ninguna propiedad de Tomcat cubre esto
  (verificado).
- **P4 pruebas**: IT de `prod` sin `DB_URL`, que **hoy no nombra `DB_URL`** (medido: Hikari dice
  `'url' must start with "jdbc"`). Se corrige con una comprobación de variables obligatorias en el
  arranque de `prod`. Además, `RequestLimitsIT` con Tomcat real, `scripts/smoke-test.sh` y un paso
  **Image** en el CI (build + tamaño, sin *push*): **+1,5 a 3 min por ejecución** (estimado). En
  local, en frío, el build tarda ≈ 70 s medidos (R3, R9).

**Hallazgo de gobierno**: la Constitution Check detecta que añadir el código de error
`PAYLOAD_TOO_LARGE` (principio I) y los dos filtros a `shared` (principio II) exige **una ADR previa**,
aunque la spec suponía lo contrario para el código de error (sección Assumptions). Se planifica la
ADR 0012 con la constitución 1.4.0 como segunda tarea, antes de tocar código (ver abajo). El dueño
lo aprobó el 2026-12-03 y el supuesto quedó corregido en las Clarifications de la spec.

## Technical Context

**Language/Version**: Java 21 (Temurin 21.0.13.1 en build y en el JRE `jlink`)

**Primary Dependencies**: Spring Boot 4.1.2 (Tomcat 11), Spring Modulith 2.1.1, Jackson 3. **Sin
dependencias Maven nuevas.** Imágenes nuevas (fijadas por *digest*, R1):
`eclipse-temurin:21-jdk` (compilación), `eclipse-temurin:21-jdk-alpine` (`jlink`) y `alpine:3.24`. Herramientas del smoke test en el anfitrión:
`curl`, `jq`.

**Storage**: PostgreSQL 17.12 del `compose.yaml` actual (mismo servicio y volumen
`tractor-pgdata` que el flujo `dev`). Sin migraciones nuevas.

**Testing**: JUnit 5 + AssertJ; unitarios de filtros con `MockHttpServletRequest`;
`@SpringBootTest(RANDOM_PORT)` + Testcontainers + `java.net.http.HttpClient` (envío *chunked* real);
IT sin BD al estilo de `StartupFailFastIT`; smoke test en bash contra la imagen real.

**Target Platform**: contenedor Linux `amd64` (Alpine/musl); local con Docker Compose (Docker ≥ 24
con BuildKit). La misma imagen servirá a Azure Container Apps (007\*).

**Project Type**: web-service (monolito modular) + artefactos de entrega (Dockerfile, compose,
scripts)

**Performance Goals**: smoke test < 10 s con la demo en marcha (SC-002). Medido en el prototipo:
arranque 6,3 s, `healthy` en ~12 s, `docker stop` 256 ms sin tareas en curso.

**Constraints**: imagen < 300 MB (`DISK USAGE` en el peor caso); UID fijo ≠ 0; solo *loopback*
(`127.0.0.1` y `::1`); cero secretos en
repositorio e imagen; front sin cambios (`http://localhost:4200` → `http://localhost:5271`); el 8080
del anfitrión ocupado (Burp Suite); flujo `dev` intacto; una réplica.

**Scale/Scope**: 1 instancia, 1 evaluador; 2 filtros, 1 configuración de arranque, 3 tests nuevos,
1 script, 1 Dockerfile, 1 servicio de compose, 1 paso de CI, documentación.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.* (constitución **v1.3.0**)

| Principio | Evaluación | Estado |
|---|---|---|
| **I. Contrato primero** | Los 9 endpoints no cambian. **Pero** "ningún … código de error fuera del contrato sin una ADR previa que lo añada": `PAYLOAD_TOO_LARGE` (413) es un código nuevo. La spec (Assumptions) supone que no exige ADR; la constitución prevalece (Gobernanza) y el precedente es el mismo (`NOT_FOUND` y `METHOD_NOT_ALLOWED` entraron por la ADR 0008). El 413 usa el formato único y `X-Trace-Id`. | ⚠️ **Requiere ADR 0012 antes del código** (T002; aprobado por el dueño) |
| **II. Monolito modular + hexagonal** | Los dos filtros van en `shared.infrastructure.web` (FR-018): técnicos, transversales, sin entidades ni tablas. **Pero** el principio enumera lo que `shared` admite y dice "Añadirle otra cosa requiere ADR"; cabeceras de seguridad y límite de cuerpo no están en la lista. La comprobación de variables de `prod` va en el paquete raíz `com.tractorstore`, fuera de todo módulo, así que no amplía `shared`. Ningún controller ni módulo de dominio cambia. | ⚠️ **Requiere ADR 0012 + constitución 1.4.0 (MINOR: amplía la lista del principio II)** (T002; aprobado por el dueño) |
| **III. Pruebas primero** | Cada pieza de código empieza en rojo: `RequestBodyLimitFilterTest`, `SecurityHeadersFilterTest`, `RequestLimitsIT` y `ProdProfileWithoutDbUrlIT`. Esta última está en rojo hoy, medido. Las IT usan PostgreSQL real (Testcontainers) o ninguna BD. Sin H2. El Dockerfile y el compose se validan con el quickstart y el smoke test (no son código Java). | ✅ |
| **IV. Datos** | Sin migraciones, tablas ni cambios de esquema. `ddl-auto=validate` intacto. | ✅ |
| **V. Eventos internos** | Sin eventos nuevos. La espera del ejecutor en el apagado (R6) protege la entrega de `OrderPlaced` a `notifications`. Una réplica, así que `republish-outstanding-events-on-restart` sigue siendo seguro (I1). | ✅ |
| **VI. Seguridad proporcionada** | Cookie de `prod` (`Secure`) sin cambios. CORS con origen exacto `http://localhost:4200`. Cero secretos: las contraseñas de compose son las públicas de `.env.example` y el `.dockerignore` va por permitidos. Se añaden `nosniff` y el límite de cuerpo. `forward-headers-strategy` sin proxy, aceptable solo por el *loopback* (documentado). | ✅ |
| **VII. Simplicidad y plazo** | Sin dependencias Maven. La pieza no exigida literalmente por la spec es `jlink` (frente a una imagen JRE estándar), justificada abajo. La fecha del 2026-12-03 de la constitución ya se cumplió; la presentación es la semana siguiente (Clarifications). | ⚠️ Justificado en *Complexity Tracking* |
| **VIII. Entregable y operable** | Multi-stage, no-root (UID 10001), health de *readiness* en el `HEALTHCHECK`, perfiles por entorno. La parte "Despliegue a Azure … Terraform … OIDC" se **secuencia** a la 007\* sin cambiar la ADR 0005; la desviación de `docs/requisitos.md` (CD) se registra como temporal (FR-024, T001). | ✅ (con desviación temporal registrada) |
| Restricciones técnicas / Flujo | Versiones sin cambios. El CI gana el paso **imagen** que la constitución ya describe (R9). Ciclo ligero sin `/speckit-clarify` ni `/speckit-analyze` por decisión del dueño (spec, Input); la spec sí tiene Clarifications. | ✅ |

**Resultado del gate**: pasa **con dos condiciones bloqueantes para el código**, que son las dos
primeras tareas de la implementación:

1. **T001 — FR-024** (petición explícita): desviación **temporal** en `docs/requisitos.md`, en la
   tabla "Desviaciones conscientes respecto a la guía". El requisito "CD: push a main → deploy →
   smoke test" y la fecha de la fila 006\* quedan pendientes de la respuesta del mentor en la
   [issue #8](https://github.com/JesusJs/the-tractor-store-backend-java/issues/8), con el enlace
   (**respondida el 2026-12-03**: [el plan B basta](https://github.com/JesusJs/the-tractor-store-backend-java/issues/8#issuecomment-7393819600); decisión registrada en `docs/requisitos.md`).
2. **T002 — `/adr` 0012** "Límite de cuerpo, `nosniff` y `PAYLOAD_TOO_LARGE`". Añade el código
   413 al contrato (principio I), amplía la lista de `shared` en el principio II (constitución
   1.3.0 → **1.4.0**, con *Sync Impact Report*) y añade una "Actualización" a la ADR 0009. El dueño
   aprobó este camino el 2026-12-03 (spec, Clarifications); la ADR en sí se revisa y aprueba como
   cualquier otra en T002.

**Re-check post-diseño (Phase 1)**: el diseño no añade nada nuevo al gate. `contracts/error-413.md`
es la fila que añadirá la ADR 0012. `contracts/demo-runtime.md` no toca la API. `data-model.md` no
tiene entidades persistentes. Siguen las mismas dos condiciones; ninguna violación queda sin
justificar.

## Project Structure

### Documentation (this feature)

```text
specs/006-despliegue-local/
├── plan.md              # Este fichero
├── research.md          # Phase 0: R1–R10 con mediciones
├── data-model.md        # Phase 1: artefactos y configuración (sin entidades persistentes)
├── quickstart.md        # Phase 1: guía de validación de punta a punta
├── contracts/
│   ├── error-413.md     # Fila 413 PAYLOAD_TOO_LARGE del error único
│   └── demo-runtime.md  # Interfaz de la demo: imagen, servicio app, variables, smoke test
├── checklists/requirements.md
└── tasks.md             # Phase 2 (/speckit-tasks; no lo crea este comando)
```

### Source Code (repository root)

```text
Dockerfile                          # NUEVO: build (jdk Ubuntu) → jre (jdk-alpine: jdeps+jlink) → alpine:3.24, UID 10001
.dockerignore                       # NUEVO: lista de permitidos (mvnw, .mvn/, pom.xml, src/main/)
compose.yaml                        # + servicio app (profiles: [demo], 127.0.0.1 y [::1]:5271→8080); postgres sin cambios
scripts/smoke-test.sh               # NUEVO
.github/workflows/ci.yml            # + paso "Image" en el job build (docker build + tamaño)

src/main/java/com/tractorstore/
└── shared/
    ├── package-info.java                          # comentario: + cabeceras de seguridad, límite de cuerpo y variables de prod
    └── infrastructure/
        ├── config/
        │   └── ProdEnvironmentConfiguration.java  # NUEVO: @Profile("prod"), exige DB_URL/DB_USER/DB_PASSWORD (enmienda review 006 #1: antes en el paquete raíz)
        └── web/
            ├── SecurityHeadersFilter.java         # NUEVO: nosniff (HIGHEST_PRECEDENCE + 1)
            └── RequestBodyLimitFilter.java        # NUEVO: 413 PAYLOAD_TOO_LARGE (HIGHEST_PRECEDENCE + 2)
src/main/resources/application.yml                 # + shutdown del ejecutor y timeout por fase (10 s)

src/test/java/com/tractorstore/
├── ProdProfileWithoutDbUrlIT.java                 # NUEVO (sin Testcontainers)
└── shared/infrastructure/web/
    ├── SecurityHeadersFilterTest.java             # NUEVO
    ├── RequestBodyLimitFilterTest.java            # NUEVO
    └── RequestLimitsIT.java                       # NUEVO (Tomcat real + Testcontainers)

docs/
├── requisitos.md                  # T001: desviación temporal (FR-024)
├── adr/0012-limite-cuerpo-nosniff-payload-too-large.md   # T002
├── adr/0009-modulo-shared-errores-web.md                 # T002: "Actualización" (ADR 0012)
├── api-contract.md                # + fila 413 (FR-017)
├── backlog.md                     # fila 006* → despliegue-local; nueva 007* despliegue-azure (FR-022, FR-023)
└── demo-local.md                  # NUEVO: arrancar, comprobar, restaurar stock, parar (FR-025)
.specify/memory/constitution.md    # T002: 1.4.0
.claude/skills/api-contract/       # T002: fila 413 si la skill copia la tabla de errores
```

**Structure Decision**: monolito existente, sin módulos nuevos. El código de P3 va en
`shared.infrastructure.web`, junto a `TraceIdFilter` (mismo patrón `OncePerRequestFilter` +
`@Order`). La comprobación de `prod` va junto a `TractorStoreApplication`: es configuración de
arranque y no pertenece a ningún módulo. Los artefactos de entrega van en la raíz y en `scripts/`.

## Orden de implementación (para `/speckit-tasks`)

1. **T001** FR-024 en `docs/requisitos.md` → **T002** ADR 0012 + constitución 1.4.0 + ADR 0009
   (esperar aprobación) → FR-017 en `docs/api-contract.md`.
2. **P4 (parte) primero en rojo**: `ProdProfileWithoutDbUrlIT` → `ProdEnvironmentConfiguration`.
3. **P3** de adentro hacia afuera: tests unitarios de los filtros (rojo) → filtros → `RequestLimitsIT`.
4. **P1**: `.dockerignore` → `Dockerfile` → medir y anotar el tamaño real en `docs/demo-local.md`
   (comprobación: quickstart §1–§2).
5. **P2**: `application.yml` (apagado) → servicio `app` en `compose.yaml` (quickstart §3–§6).
6. **P4**: `scripts/smoke-test.sh` → paso **Image** en CI.
7. Documentación: `docs/demo-local.md`, filas 006\*/007\* de `docs/backlog.md` (FR-022, FR-023).
8. Pedido completo desde el front (quickstart §5). Si falla la cookie `Secure`, aplicar el
   *override* de R10 **citando el fallo**.

## Riesgos

| Riesgo | Mitigación |
|---|---|
| `jlink` omite un módulo cargado por reflexión → fallo en ejecución, no en build | `jdeps` recalculado en cada build + módulos extra; el smoke test recorre BD, JSON, cookie y eventos sobre la imagen real; el paso Image del CI solo prueba que construye, no que arranca |
| Anfitrión sin IPv6 en *loopback*: el mapeo `[::1]` impide arrancar `app` | Documentado en `docs/demo-local.md` con el remedio (override local no versionado); no afecta a Docker Desktop ni al equipo del autor (R5) |
| El wrapper de Maven no descarga en una etapa Alpine (busybox `wget` + DNS de Docker Desktop, medido) | Compilación en `eclipse-temurin:21-jdk` (Ubuntu, `curl`); Alpine solo para `jlink` y la imagen final (R3) |
| El navegador rechaza la cookie `Secure` en `http://localhost` | *Override* solo en el servicio de compose, con el fallo citado (FR-011, R10) |
| El paso Image alarga el job `build` **+1,5 a 3 min** (estimado a partir de ≈ 70 s medidos en frío en local más la descarga de ~420 MB de imágenes base) | Aceptado por el dueño; sin caché de BuildKit entre ejecuciones para no añadir piezas; `timeout-minutes: 10` en el paso; el tiempo real del primer run del PR se anota en `docs/demo-local.md` |
| Imagen `alpine`/`temurin` fijada por *digest* queda sin parches | Actualizar *digest* en la 010 (Dependabot `docker` junto al de `github-actions`) — se propone añadirlo a esa fila |

## Complexity Tracking

| Desviación / complejidad | Por qué hace falta | Alternativa más simple descartada porque |
|---|---|---|
| JRE propio con `jdeps` + `jlink` sobre `alpine:3.24` (etapa extra del Dockerfile; tres módulos a mano justificados en R1b) | Requisito < 300 MB de `docs/requisitos.md` (FR-003). Medido: es la única variante que lo cumple con el almacén de containerd (246 MB de `DISK USAGE` frente a 389–585 MB) | `eclipse-temurin:21-jre-alpine` mide 287 MB de suma de capas (13 MB de margen) y 423 MB de `DISK USAGE`; distroless 266/389 MB y sin herramienta para el `HEALTHCHECK` (R1) |
| `PAYLOAD_TOO_LARGE` sin estar en el contrato (principio I) | FR-016/FR-017: el límite de 64 KB pasa del *ingress* a la app | No hay alternativa sin código nuevo: un 413 con otro `code` también es código nuevo. Se resuelve con la ADR 0012 (T002), no se deja como violación |
| `shared` admite dos filtros nuevos (principio II) | FR-018 los ubica en `shared`; son transversales y técnicos | El paquete raíz los sacaría de la frontera modular documentada y contradiría FR-018. Se resuelve con la ADR 0012 + constitución 1.4.0 (T002) |
| Desviación temporal de "CD: push a main → deploy → smoke test" y de la fecha de la fila 006\* | Plan B por falta de Azure para la presentación (issue #8) | Ninguna; registrada como temporal en `docs/requisitos.md` (FR-024, T001) y cerrada por la 007\* |
| ~~Clase de configuración `prod` en el paquete raíz~~ → en `shared.infrastructure.config` (enmienda de la review 006 #1: ADR 0012, punto 5, y principio II de la constitución 1.4.0) | AS4.5 exige que la causa nombre `DB_URL`, y hoy no la nombra (medido) | El mensaje de Hikari no nombra la variable; un `EnvironmentPostProcessor` necesita registro en `spring.factories` (R9). El paquete raíz quedó descartado por la misma razón que los filtros (ADR 0012, Alternativas) |
