# Data Model: Despliegue local con Docker (006\*)

Esta spec **no añade entidades persistentes, tablas ni migraciones** (principio IV intacto). Las
"entidades" de la spec son artefactos de entrega y un valor del contrato de errores; aquí se fijan
sus atributos verificables, sus reglas y sus estados.

## 1. Imagen de la aplicación

| Atributo | Valor | Regla / origen | Cómo se verifica |
|---|---|---|---|
| Etapas | `build` → `jre` → final | FR-001, R1, R3 | `Dockerfile` |
| Compilación | etapa `build` sobre `eclipse-temurin:21-jdk@sha256:c861c938…` (Ubuntu) | R3 | `Dockerfile` |
| Base final | `alpine:3.24@sha256:f59abe65…` | R1 | `docker history` |
| JRE | `jlink` desde `eclipse-temurin:21-jdk-alpine@sha256:c07bb82e…`, `jdeps --recursive` + `jdk.management,jdk.crypto.ec,jdk.zipfs` (lista completa en R1b) | R1, R1b | `docker run … java --list-modules` |
| Tamaño | < 300 MB en `DISK USAGE` y en suma de capas (prototipo: 246 MB / 141,5 MB) | FR-003 | `docker image ls`; paso Image del CI |
| Usuario | `10001:10001`, sin *shell* de login ni contraseña | FR-002 | `docker compose exec app id -u` → `10001` |
| PID 1 | `java … org.springframework.boot.loader.launch.JarLauncher` (forma *exec*) | FR-002 | `/proc/1/cmdline` |
| Puerto interno | `8080` (`EXPOSE 8080`; sin `server.port`) | R5 | `docker inspect` |
| `HEALTHCHECK` | `wget -q -T 7 -O /dev/null http://127.0.0.1:8080/actuator/health/readiness`, `interval 10s`, `timeout 8s`, `start-period 60s`, `retries 3` | FR-004, R2 | `docker inspect -f '{{.State.Health.Status}}'` |
| Contenido | solo JRE + capas de la app; sin `.env`, `target/`, `.git/`, `src/test/` | FR-005, R4 | quickstart §2 |
| Secretos | ninguno; toda la configuración por entorno en ejecución | FR-008, principio VI | gitleaks + inspección de `ENV` en `docker inspect` |

**Estados de salud** (Docker): `starting` → `healthy` (readiness `UP`) ⇄ `unhealthy` (readiness
503 o sin respuesta en 8 s, 3 veces seguidas). Medido: `healthy` en ~12 s; `unhealthy` ~25 s
después de parar la BD; vuelve a `healthy` al arrancarla.

## 2. Servicio de demo `app` (compose)

| Atributo | Valor | Regla |
|---|---|---|
| Perfil de compose | `demo` (`postgres` sigue sin perfil) | FR-006, SC-008 |
| Build | `context: .`, `Dockerfile` de la raíz | FR-006 |
| Dependencia | `depends_on: postgres: condition: service_healthy` | FR-007 |
| Perfil Spring | `SPRING_PROFILES_ACTIVE=prod` | FR-008 |
| Puertos | `"127.0.0.1:5271:8080"` y `"[::1]:5271:8080"` (solo *loopback*, IPv4 e IPv6) | FR-009, R5 |
| Réplicas | 1 (sin `deploy.replicas`, sin `scale`) | FR-012 (I1) |
| Parada | `stop_grace_period: 30s` (> 10 s web + 10 s ejecutor) | FR-013, R6 |
| Variables | ver [contracts/demo-runtime.md](contracts/demo-runtime.md) | FR-008, FR-010 |

**Ciclo de vida**: `docker compose --profile demo up -d --build` → `postgres` `healthy` → `app`
`starting` → migra (Flyway) → `healthy`. `docker compose --profile demo stop` → SIGTERM a la JVM →
Tomcat deja de aceptar y espera peticiones (≤ 10 s) → el ejecutor espera tareas (≤ 10 s) → salida.

## 3. Configuración de aplicación que cambia

| Clave (`application.yml`, todos los perfiles) | Valor | Regla |
|---|---|---|
| `spring.task.execution.shutdown.await-termination` | `true` | FR-013 |
| `spring.task.execution.shutdown.await-termination-period` | `10s` | FR-013 |
| `spring.lifecycle.timeout-per-shutdown-phase` | `10s` | R6 (por defecto 30 s) |
| `server.shutdown` | **no se añade**: `graceful` por defecto en Boot 4.1 (comentario con la fuente) | FR-014, R6 |

`application-prod.yml` no cambia. En el arranque de `prod`, `ProdEnvironmentConfiguration` exige
que `DB_URL`, `DB_USER` y `DB_PASSWORD` existan. Si falta alguna, el arranque falla con
`Could not resolve placeholder '<VAR>'` (AS4.5, R9).

## 4. Límites de petición (P3)

| Regla | Valor | Notas |
|---|---|---|
| Tamaño máximo del cuerpo | **65 536 bytes** (65 536 pasa; 65 537 → 413) | Assumptions; cualquier método y ruta |
| Con `Content-Length` > límite | 413 sin leer el cuerpo | R7 |
| Sin `Content-Length` (*chunked*) | lee como mucho 65 537 bytes; si llega → 413; si no, sigue con los bytes ya leídos | R7 |
| Orden de filtros | `TraceIdFilter` (MAX) → `SecurityHeadersFilter` (MAX+1) → `RequestBodyLimitFilter` (MAX+2) → … → MVC (CORS, controllers) | 413 antes que el 403 de CORS |
| Cabecera de toda respuesta | `X-Content-Type-Options: nosniff` | FR-015 |

## 5. Error `PAYLOAD_TOO_LARGE`

Valor nuevo del formato de error único: status **413**, `code` `PAYLOAD_TOO_LARGE`, `message`
`Payload too large`, sin `details`, `traceId` igual a la cabecera `X-Trace-Id`. Detalle y ejemplo en
[contracts/error-413.md](contracts/error-413.md). No es un `ErrorKind` de negocio (`shared.error` no
cambia): lo produce el filtro técnico, no un dominio.
