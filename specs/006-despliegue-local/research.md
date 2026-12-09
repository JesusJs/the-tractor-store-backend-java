# Research: Despliegue local con Docker (006\*)

Fecha de las mediciones: 2026-12-03, en el equipo del autor (Docker 29.9.2, almacén de imágenes
de containerd, `linux/amd64`). Prototipos construidos en un directorio temporal con el jar real de
la rama (`./mvnw package -DskipTests`, 66,8 MB) extraído por capas con
`java -Djarmode=tools -jar app.jar extract --layers --launcher`. Los prototipos no se versionan; el
`Dockerfile` definitivo se escribe en la implementación.

---

## R1 — Imagen base de ejecución (FR-001, FR-003)

### Cómo leer "`docker image ls` < 300 MB"

Con el almacén de containerd (el de este equipo), `docker image ls` muestra dos columnas:
`DISK USAGE` (capas descomprimidas **más** los blobs comprimidos) y `CONTENT SIZE` (comprimido).
Con el almacén clásico `overlay2` (habitual en los *runners* de GitHub) la única columna `SIZE` es
el tamaño descomprimido, que equivale a la suma de capas de `docker history`. El requisito se
cumple **en el peor caso**: `DISK USAGE` < 300 MB, que implica también suma de capas < 300 MB.

### Medidas (imagen completa = base + aplicación extraída, usuario 10001)

| Variante | Base | Suma de capas | `DISK USAGE` | `CONTENT SIZE` | `wget`/`curl` | ¿< 300 MB en el peor caso? |
|---|---|---|---|---|---|---|
| A | `eclipse-temurin:21-jre` (Ubuntu 26.04) | 409,8 MB | 585 MB | 175 MB | ambos | ❌ |
| B | `eclipse-temurin:21-jre-alpine` | 287,0 MB | 423 MB | 137 MB | `wget` (busybox) | ❌ (y solo 13 MB de margen en suma de capas) |
| C | `gcr.io/distroless/java21-debian12:nonroot` | 266,5 MB | 389 MB | 123 MB | ninguno | ❌ |
| **D** | **`alpine:3.24` + JRE propio con `jlink`** (desde `eclipse-temurin:21-jdk-alpine`) | **141,5 MB** | **246 MB** | **104 MB** | `wget` (busybox) | ✅ |

Desglose de D: JRE `jlink` 60,8 MB + aplicación 65,4 MB + Alpine ~13 MB.

Bases medidas solas (`DISK USAGE`): `21-jre` 462 MB, `21-jre-alpine` 296 MB, distroless 261 MB,
`alpine:3.24` 13 MB. Java: Temurin 21.0.13.1 en A, B y D; distroless trae 21.0.10.

- **Decision**: variante **D**. Etapa `jre` sobre `eclipse-temurin:21-jdk-alpine` que, sobre el
  jar ya extraído por capas, calcula los módulos con `jdeps --print-module-deps` y construye el JRE con `jlink --strip-debug --no-man-pages --no-header-files --compress=zip-6`.
  Etapa final `alpine:3.24` (misma versión de Alpine que el JDK: 3.24.4, mismo `musl`). La
  compilación va en una etapa aparte sobre `eclipse-temurin:21-jdk` (Ubuntu; R3). Imágenes fijadas
  por *digest*:
  - `eclipse-temurin:21-jdk@sha256:c861c938f5ca89b5f2c22ac53d1dc270a1b029bace4fbccb6aa7966d569656d0` (compilación)
  - `eclipse-temurin:21-jdk-alpine@sha256:c07bb82e004a166b5d3d63b84ad70e2e822f228505e2e0c0b8dfdc2890d22f13`
  - `alpine:3.24@sha256:f59abe656b692d901e184be3445e084786602108599d2a51d229c0f5a48c71bf`
- **Módulos**: ver R1b. La lista de `jdeps` no se mantiene a mano: se recalcula en cada build, así
  que una dependencia nueva arrastra su módulo; solo los añadidos a mano están escritos en el
  `Dockerfile`, con un comentario que remite a R1b.
- **Comprobado con el prototipo D** contra el `postgres` de `compose.yaml` y perfil `prod`:
  arranca en 6,3 s, migra, `readiness` `UP`, `healthy` a los ~12 s, `id` → `uid=10001`, PID 1 =
  `java …JarLauncher`, 323 MiB de RAM en reposo.
- **Rationale**: es la única variante que cumple el requisito con cualquier almacén de imágenes y
  deja ~54 MB de margen en el peor caso (y ~158 MB en suma de capas) para dependencias futuras.
  Mantiene `wget` para el `HEALTHCHECK` sin añadir nada (R2).
- **Alternatives considered**: A (demasiado grande), B (pasa por 13 MB solo con el almacén
  clásico; con containerd no), C (no pasa con containerd, sin *shell* ni herramienta HTTP, JDK
  más antiguo). Riesgo aceptado de D: un módulo cargado por reflexión que `jdeps` no detecte
  fallaría en ejecución, no en el build → lo cubre el smoke test (R9), que recorre arranque, BD,
  JSON, cookie y eventos sobre la imagen real.

## R1b — Módulos del JRE `jlink` (lista y porqué)

**Cómo se calculan**: en la etapa `jre`, un único `jdeps --ignore-missing-deps --recursive
--multi-release 21 --print-module-deps --class-path 'BOOT-INF/lib/*'` sobre las clases de la
aplicación (4,6 s), más los módulos añadidos a mano. Se comparó con la unión de `jdeps` **jar por
jar** sobre los ~120 jars de `BOOT-INF/lib`. Es un superconjunto, pero tardó **305 s** (relee el
classpath entero por cada jar) y algún jar devuelve una lista vacía que rompe `--add-modules`, medido.
La única diferencia útil entre ambos fue `jdk.management` (lo usa `micrometer-core` y el recursivo
no lo alcanza desde nuestro código), así que se añade a mano. Los demás módulos que solo salían
jar por jar (`java.logging`, `java.naming`, `java.sql`, `java.xml`) entran igualmente como
dependencias de módulo: `java --list-modules` en la imagen final los muestra. Medido el 2026-12-03
con el jar de la rama. "Consumidores" son los jars de
más abajo en la cadena que lo referencian; `jdeps` también lista a todos los que dependen de
ellos (p. ej. todos los `spring-boot-*`), que se omiten.

| Módulo | Origen | Consumidores principales (jdeps) | Para qué |
|---|---|---|---|
| `java.base` | siempre | todos | núcleo de la JVM |
| `java.compiler` | jdeps | `spring-core` | `javax.lang.model` (soporte AOT de Spring) |
| `java.desktop` | jdeps | `spring-beans`, `hibernate-core`, `postgresql`, `flyway-core`, `jackson-databind`, `snakeyaml`, `logback-core`, `commons-lang3` | `java.beans` (introspección de propiedades); no se usa AWT/Swing pero vive en este módulo |
| `java.instrument` | jdeps | `byte-buddy`, `aspectjweaver`, `hibernate-core`, `spring-context` | agentes y *load-time weaving* (proxies de Hibernate) |
| `java.logging` | dependencia de módulo (`java.sql`, `java.management`…) | `jboss-logging`, `commons-logging`, `jakarta.activation-api` | `java.util.logging` (puenteado a Logback) |
| `java.management` | jdeps | `spring-boot`, `hibernate-core`, `postgresql`, `logback-core` | JMX (MBeans de Hikari, Boot y Logback) |
| `java.naming` | dependencia de módulo (`java.management`, `java.sql.rowset`) | `spring-context`, `hibernate-core`, `postgresql`, `logback-core` | JNDI (búsquedas opcionales de `DataSource`) |
| `java.net.http` | jdeps | `spring-web` | `java.net.http.HttpClient` (`JdkClientHttpRequestFactory`) |
| `java.prefs` | jdeps | `spring-beans` | `java.util.prefs` (referencias de Spring; la app no lo usa) |
| `java.rmi` | jdeps | `hibernate-core`, `micrometer-core`, `spring-tx` | tipos RMI referenciados en JMX y Hibernate |
| `java.scripting` | jdeps | `spring-context`, `spring-webmvc` | `javax.script` (soporte de *scripting* y `ScriptTemplateView`) |
| `java.security.jgss` | jdeps | `postgresql`, `hibernate-core`, `micrometer-core`, `logback-core` | GSSAPI/Kerberos (autenticación opcional del driver de PostgreSQL) |
| `java.sql` | dependencia de módulo (`java.sql.rowset`) | `postgresql`, `hibernate-core`, `flyway-core`, `jakarta.persistence-api`, `jackson-databind` | JDBC |
| `java.sql.rowset` | jdeps | `spring-jdbc` | `javax.sql.rowset` (`SqlRowSet`) |
| `java.xml` | dependencia de módulo (`java.sql`, `java.desktop`) | `istack-commons-runtime`, `txw2`, `spring-core`, `jackson-databind`, `aspectjweaver` | parsers XML (JAXB que arrastra Hibernate, Spring) |
| `jdk.jfr` | jdeps | `spring-core` | `FlightRecorderApplicationStartup` |
| **`jdk.management`** | **a mano** | `micrometer-core` (solo lo detecta el análisis jar por jar) | métricas de la JVM (`com.sun.management`); sin él, Micrometer degrada en silencio |
| `jdk.unsupported` | jdeps | `spring-core`, `micrometer-*`, `aspectjweaver`, `archunit` (está en `BOOT-INF/lib`: dependencia de ejecución de Spring Modulith) | `sun.misc.Unsafe` |
| **`jdk.crypto.ec`** | **a mano** | ninguno por código: es el proveedor `SunEC`, que se registra por `java.security` y `jdeps` no lo ve | criptografía de curva elíptica para TLS (ECDHE, certificados EC). La demo local no usa TLS, pero la 007\* conecta a PostgreSQL Flexible con TLS obligatorio. Sin el módulo, el *handshake* fallaría en ejecución y no en el build. En Java 21 aún es un módulo aparte; en 22+ se integra en `java.base` |
| **`jdk.zipfs`** | **a mano** | `spring-core` y `aspectjweaver` llaman a `FileSystems.newFileSystem` (búsqueda de clases en los jars) | el proveedor del sistema de ficheros `jar:` se descubre con `ServiceLoader`, que `jdeps` no ve |
| ~~`jdk.naming.dns`~~ | descartado | ningún jar referencia `com.sun.jndi.dns` ni URLs `dns:` (búsqueda en los `.class`) | estaba en el prototipo por precaución; sin consumidor, YAGNI |

Comprobación de la imagen final (`docker exec … java --list-modules`, 2026-12-03): `java.base,
java.compiler, java.datatransfer, java.desktop, java.instrument, java.logging, java.management,
java.naming, java.net.http, java.prefs, java.rmi, java.scripting, java.security.jgss,
java.security.sasl, java.sql, java.sql.rowset, java.transaction.xa, java.xml, jdk.crypto.ec,
jdk.jfr, jdk.management, jdk.unsupported, jdk.zipfs`. `java.datatransfer`, `java.security.sasl` y
`java.transaction.xa` llegan como dependencias de otros módulos. Con esa imagen: `healthy`,
`Set-Cookie: ts_session=…; Secure; HttpOnly; SameSite=Lax` y `GET /catalog/stores` correcto, sin
errores en el log.

Fuera a propósito: `jdk.localedata` (solo locales `en`/raíz; la API responde en inglés),
`jdk.charsets` (PostgreSQL usa UTF-8, que está en `java.base`), `jdk.jdwp.agent` (sin depuración
remota en la imagen).

Riesgo: un módulo cargado por reflexión que no esté en la tabla rompería la app al ejecutarse, no
al construir. Lo cubren el arranque del contenedor (`healthy`) y el smoke test (R9).

## R2 — `HEALTHCHECK` (FR-004)

| Opción | Coste en imagen | Comportamiento medido |
|---|---|---|
| **`wget` de busybox (ya en Alpine)** | **0 MB** | `healthy` a los ~12 s; con la BD parada pasa a `unhealthy` a los ~25 s; vuelve a `healthy` al arrancarla |
| `curl` instalado con `apk` | ~+8 MB (no medido en la imagen: descartado antes) | igual que `wget` |
| Clase Java propia (`java -cp … HealthCheck`) | 0 MB | arranca una JVM en cada comprobación (cientos de MB y segundos de CPU cada 10 s); descartada |
| Sin `HEALTHCHECK` (solo `healthcheck` en compose) | 0 MB | incumple FR-004 (la imagen debe declararlo) |

- **Medida real con la imagen definitiva (T008, 2026-12-04)**: `healthy` a los **10 s**; con
  `postgres` parado pasa a `unhealthy` a los **41 s** (no ~25 s: cada intento puede esperar hasta
  5 s a Hikari, uno cada 10 s y hacen falta 3 fallos seguidos); vuelve a `healthy` 10 s después de
  arrancar `postgres`.
- **Decision**: `HEALTHCHECK --interval=10s --timeout=8s --start-period=60s --retries=3 CMD wget -q
  -T 7 -O /dev/null http://127.0.0.1:8080/actuator/health/readiness || exit 1`. Busybox `wget` sale
  con ≠ 0 ante un 503.
- **Rationale de los tiempos**: con la BD caída, *readiness* tarda hasta 5 s en contestar
  (Hikari `connection-timeout` 5000 ms en `application.yml`). Con `--timeout=3s` el prototipo se
  marcó `unhealthy` por *timeout*, no por el 503: correcto pero por la razón equivocada. Con 8 s
  el 503 llega antes del *timeout*. `127.0.0.1` y no `localhost` dentro del contenedor para no
  depender de la resolución IPv6.
- **Alternatives considered**: las de la tabla. Azure Container Apps ignora el `HEALTHCHECK` de la
  imagen y usa sus propias *probes* (spec 007\*); no estorba.

## R3 — Construcción: Maven en el contenedor y caché por capas (FR-001, FR-005)

- **Hallazgo (medido)**: con la compilación en `eclipse-temurin:21-jdk-alpine`, el wrapper (que
  descarga Maven con `wget`) falló con `wget: bad address 'repo.maven.apache.org'`. Pasa en Docker
  Desktop de este equipo, aunque `nslookup` sí resuelve desde el mismo contenedor: es el resolutor
  de `musl`/busybox. Con `eclipse-temurin:21-jdk` (Ubuntu, glibc, `curl`) descarga sin problema.
- **Decision**: etapa `build` sobre `eclipse-temurin:21-jdk` (Ubuntu, fijada por *digest*); Alpine
  queda solo para `jlink` (necesita el JDK `musl` para producir un JRE `musl`) y para la imagen
  final. El tamaño de las etapas intermedias no cuenta para la imagen final:
  1. `COPY mvnw pom.xml` + `.mvn/` y `RUN --mount=type=cache,target=/root/.m2 ./mvnw -B
     dependency:go-offline` (capa de dependencias que solo cambia con `pom.xml`).
  2. `COPY src/main` y `RUN --mount=type=cache,target=/root/.m2 ./mvnw -B package
     -Dmaven.test.skip=true -Dspotless.check.skip=true` y extracción por capas
     (`java -Djarmode=tools -jar … extract --layers --launcher`).
  3. Etapa `jre` (R1, R1b): `jdeps` + `jlink` sobre la extracción copiada de `build`.
  4. Etapa final: `COPY --from` de `dependencies/`, `spring-boot-loader/`,
     `snapshot-dependencies/` y `application/` en ese orden (la capa de dependencias se reutiliza
     cuando solo cambia el código).
- `-Dmaven.test.skip=true` (no compila tests) porque el contexto no incluye `src/test` (R4); los
  tests corren en el CI y en `./mvnw verify`, no en la imagen.
- El *wrapper* es `only-script` y descarga Maven 3.10.1 con `curl` en la etapa Ubuntu.
- **Tiempos medidos en frío** (`docker build --no-cache`, sin caché de `~/.m2`, imágenes base ya
  descargadas, 12 núcleos): `dependency:go-offline` 43,7 s; `package` 11,2 s; etapa `jre`
  (`jdeps` recursivo + `jlink`) 10,5 s; total ≈ **70 s**. Reconstrucción con caché y sin cambios:
  21 s. Una primera ejecución de `go-offline` con `-q` se quedó más de 20 min sin salida y hubo que
  pararla; la repetición sin `-q` tardó 44 s. No se reprodujo, pero por eso el paso de CI lleva
  `timeout-minutes` y Maven sin `-q` (R9).
- **Medida real con el `Dockerfile` definitivo (T007, 2026-12-04)**: build en frío **305 s**, casi
  todo en `dependency:go-offline` (**236 s**; la caché `--mount=type=cache` de `/root/.m2` empezaba
  vacía y la descarga de Maven Central fue más lenta que en el prototipo); `package` 46 s; etapa
  `jre` 10 s. Las reconstrucciones siguientes reutilizan la caché. Imagen: 246 MB de `DISK USAGE`
  y 141,6 MB de suma de capas, como el prototipo.
- **Alternatives considered**: copiar el jar construido en el anfitrión (incumple "sin Java ni
  Maven en el anfitrión", SC-001); `spring-boot:build-image` con *buildpacks* (no es un
  `Dockerfile`, que exige `docs/requisitos.md`; imagen mayor y menos control); jar único sin
  extraer (cada cambio de código invalida 66 MB de capa).

## R4 — `.dockerignore` (FR-005)

- **Decision**: lista de **permitidos**: `*` y luego `!mvnw`, `!.mvn/`, `!pom.xml`, `!src/main/`.
  Así `.env`, `.env.*`, `target/`, `.git/`, `.idea/`, `.claude/`, `infra/`, `docs/`, `specs/` y
  cualquier fichero nuevo quedan fuera por defecto.
- **Rationale**: con una lista de excluidos, un fichero secreto nuevo con un nombre no previsto
  entraría en el contexto; con permitidos, no. Se verifica construyendo con un `.env` y un
  `target/` presentes y listando el sistema de ficheros de la imagen (quickstart §2).
- **Alternatives considered**: lista de excluidos (`target/`, `.git/`, `.env*`…): más frágil.

## R5 — Puerto 5271 y `localhost` → `::1` (FR-009, edge case)

- **Decision** (ajustada por el dueño tras el plan, Clarifications de la spec): la app escucha en el
  **8080 dentro del contenedor** (sin `server.port`) y compose la publica en las **dos interfaces
  de *loopback***: `"127.0.0.1:5271:8080"` y `"[::1]:5271:8080"`.
- **Rationale**: la imagen queda idéntica para Azure (ACA apunta a `targetPort` 8080 en la 007\*);
  el 5271 es una necesidad del front local, no de la imagen. El 8080 del anfitrión (Burp Suite) no
  se usa porque nunca se publica.
- **`localhost` con `::1` primero** (medido): en este equipo `getent ahosts localhost` devuelve
  `::1` primero. `curl -v http://localhost:5271/...` intenta `[::1]:5271`, recibe *connection
  refused* y pasa a `127.0.0.1:5271` → 200. Chrome y Firefox hacen el mismo *fallback* ante un
  rechazo inmediato; se comprueba con el pedido desde el front (quickstart §5).
- **Doble mapeo, medido**: con `-p 127.0.0.1:5271:8080 -p '[::1]:5271:8080'`, `docker port`
  muestra ambos y `curl -v http://localhost:5271/...` conecta **directamente** por `::1`
  (`Established connection to localhost (::1 port 5271)`), sin depender del *fallback* del
  cliente. Sigue siendo solo *loopback*: nada se publica en interfaces de red.
- **Coste aceptado**: en un anfitrión sin IPv6 en *loopback* (p. ej. `ipv6.disable=1`) Docker no
  puede enlazar `[::1]` y el contenedor no arranca. `docs/demo-local.md` documenta el síntoma y el
  remedio (quitar esa línea en una copia local o con un `compose.override.yaml` no versionado).
  Docker Desktop y Linux con IPv6 por defecto (como el equipo del autor) no lo sufren.
- **Alternatives considered**: solo `127.0.0.1` confiando en el *fallback* IPv4 del cliente
  (funciona con `curl`, medido, pero depende del navegador); `server.port=5271` en el contenedor
  (la imagen dejaría de ser la de Azure o necesitaría otra variable); `network_mode: host`
  (expone en todas las interfaces y no funciona igual en Docker Desktop).

## R6 — Apagado ordenado (FR-013, FR-014)

Verificado con la documentación oficial de **Spring Boot 4.1** (skill `spring-boot-4-notes`; las
URLs sin versión ya sirven la 4.2, por eso se citan las de 4.1):

- `server.shutdown` vale **`graceful` por defecto** con Tomcat, Jetty y Reactor Netty
  ([graceful-shutdown 4.1](https://docs.spring.io/spring-boot/4.1/reference/web/graceful-shutdown.html):
  *"Graceful shutdown is enabled by default…"*; por defecto desde Boot 3.4,
  [release notes 3.4](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-3.4-Release-Notes)).
- `spring.lifecycle.timeout-per-shutdown-phase`: por defecto `30s`.
- `spring.task.execution.shutdown.await-termination`: existe, por defecto `false`;
  `…await-termination-period`: existe, sin valor por defecto documentado
  ([application-properties 4.1](https://docs.spring.io/spring-boot/4.1/appendix/application-properties/index.html)).
- Tomcat sigue siendo el servidor embebido por defecto (Tomcat 11.0.x,
  [how-to/webserver 4.1](https://docs.spring.io/spring-boot/4.1/how-to/webserver.html)).
- **Comprobado con el prototipo D**: `docker stop` → log `Commencing graceful shutdown. Waiting for
  active requests to complete` → `Graceful shutdown complete` → `No publications outstanding!` →
  cierre de Hikari; salida 143 (SIGTERM recibido por la JVM como PID 1) en 256 ms.
- **Medida real con la imagen definitiva (T008, 2026-12-04)**: la misma secuencia de logs; `docker
  stop` en < 1 s y **código de salida 143** (128 + 15, SIGTERM: es la salida normal de la JVM, no un
  error).

- **Decision**:
  - **No** se añade `server.shutdown` (ya es `graceful`; FR-014 lo pide solo si no lo está). Se
    cita la fuente en un comentario de `application.yml` y en `docs/demo-local.md`.
  - En `application.yml` (todos los perfiles): `spring.task.execution.shutdown.await-termination:
    true`, `…await-termination-period: 10s` y `spring.lifecycle.timeout-per-shutdown-phase: 10s`
    (fija el tope de la fase web, que por defecto es 30 s).
  - En compose: `stop_grace_period: 30s` > 10 s (web) + 10 s (ejecutor) + margen.
  - `ENTRYPOINT` en forma *exec* (`["java", …]`), sin `sh -c`.
- **Rationale**: el listener de `notifications` (`@ApplicationModuleListener`, asíncrono) corre en
  el ejecutor de tareas de Boot; sin `await-termination` se cortaría y el registro de
  publicaciones lo reenviaría al arrancar (correcto, pero duplica la línea de log).
- **Alternatives considered**: dejar 30 s por fase y un `stop_grace_period` de 45 s (paradas de la
  demo más lentas sin beneficio); `tini`/`dumb-init` como PID 1 (innecesario: la JVM recibe la
  señal y no crea procesos hijos).

## R7 — Límite de cuerpo de 65 536 bytes con 413 `PAYLOAD_TOO_LARGE` (FR-016)

### Hechos

- Ninguna propiedad de Boot 4.1 limita el cuerpo de **cualquier** petición: `server.tomcat.
  max-http-form-post-size` (2 MB) solo aplica a formularios, `server.tomcat.max-swallow-size`
  (2 MB) es lo que Tomcat descarta tras una respuesta temprana, y `server.max-http-request-header-
  size` es de cabeceras. Los límites de Jackson (`spring.jackson.factory.constraints.read.*`) son
  de longitud de cadenas/anidamiento, no de bytes, y producirían 400.
- **Comprobado hoy** con el prototipo D: un `POST /api/v1/orders` *chunked* de 70 000 bytes recibe
  **400** (`MALFORMED_REQUEST`), no 413.
- CORS está en Spring MVC (`CorsConfiguration` implementa `WebMvcConfigurer`), es decir, **después**
  de los filtros de servlet.

### Decision

Filtro `RequestBodyLimitFilter` en `shared.infrastructure.web` (`OncePerRequestFilter`,
`@Order(Ordered.HIGHEST_PRECEDENCE + 2)`, después de `TraceIdFilter` para que el `traceId` ya esté
en el MDC y en `X-Trace-Id`):

1. `Content-Length` conocido y > 65 536 → 413 inmediato, **sin leer** el cuerpo.
2. `Content-Length` conocido y ≤ 65 536 → la petición pasa intacta (Tomcat no entrega más bytes de
   los declarados).
3. Cuerpo por trozos (`Transfer-Encoding: chunked`, longitud desconocida) → lee como mucho
   65 537 bytes; si llega al byte 65 537 → 413; si no, sigue la cadena con un
   `HttpServletRequestWrapper` que sirve los bytes ya leídos (`getInputStream`/`getReader`, y
   `getContentLength` con la longitud real).
4. La respuesta 413 la escribe el propio filtro: `Content-Type: application/json`, cuerpo
   `ApiError("PAYLOAD_TOO_LARGE", "Payload too large", null, traceId)` serializado con el
   `JsonMapper` de Spring (Jackson 3, el mismo que usa MVC) y `Connection: close` (el resto del
   cuerpo no se lee). `X-Trace-Id` ya lo puso `TraceIdFilter`; `nosniff` lo pone R8 antes.

- **Orden frente a CORS** (edge case): el 413 se aplica **antes** que el 403 de CORS, porque el
  filtro corre antes que MVC. Es lo más barato (no se lee el cuerpo) y el navegador no expone la
  respuesta a un origen no permitido de todos modos. Se fija con un test.
- **Rationale**: un único punto, antes de MVC y para todas las rutas (incluido actuator y un `GET`
  con cuerpo). Memoria acotada: como mucho 64 KB por petición *chunked* en curso. Leer por
  adelantado solo en el caso *chunked* evita tocar las peticiones normales.
- **Alternatives considered**:
  - Envolver siempre el `InputStream` con un contador que lance al pasar el límite: la excepción
    saltaría dentro de Jackson y MVC la convertiría en `HttpMessageNotReadableException` → 400; habría
    que desenvolver causas en `GlobalExceptionHandler` y además tratar las rutas sin MVC.
  - Lanzar una excepción desde el filtro hacia `GlobalExceptionHandler`: los `@RestControllerAdvice`
    no ven excepciones de filtros.
  - Propiedades de Tomcat: no existe ninguna que aplique (ver Hechos).
  - Proxy/ingress delante: no hay en la demo local (es justo el motivo de trasladarlo a la app).

## R8 — `X-Content-Type-Options: nosniff` (FR-015)

- **Decision**: filtro `SecurityHeadersFilter` en `shared.infrastructure.web`
  (`@Order(Ordered.HIGHEST_PRECEDENCE + 1)`) que pone la cabecera **antes** de continuar la cadena,
  de modo que la llevan las respuestas de éxito, las de error del contrato, el 413 del filtro de R7,
  el 403 de CORS y las de actuator (también un 503 de *readiness*).
- **Rationale**: el proyecto no usa Spring Security (que la pondría por defecto); un filtro de
  pocas líneas es lo más simple. Ponerla al principio evita que se pierda si algo hace *commit* de
  la respuesta antes.
- **Alternatives considered**: añadirla en `TraceIdFilter` (mezcla responsabilidades);
  Spring Security solo por una cabecera (dependencia nueva, cambia la cadena de filtros y CORS);
  `ResponseBodyAdvice` (no cubre actuator ni respuestas sin cuerpo).

## R9 — Pruebas: IT de `prod` sin `DB_URL`, tests de P3, smoke test y CI (FR-019..FR-021)

### `prod` sin `DB_URL` (FR-019) — hallazgo

**Comprobado** con el prototipo D (perfil `prod`, `DB_USER` y `DB_PASSWORD` presentes, sin
`DB_URL`): la app no arranca, pero la causa es `IllegalArgumentException: 'url' must start with
"jdbc"` (Hikari). **No nombra `DB_URL`**: Boot deja el marcador `${DB_URL}` sin resolver como texto
literal al enlazar propiedades. Hoy FR-019 / AS4.5 **no se cumplen**; la IT nueva empieza en rojo.

- **Decision**: clase de configuración `@Profile("prod")` en el paquete raíz `com.tractorstore`
  (configuración de arranque de la aplicación, no de un módulo ni de `shared`) con un
  `static BeanFactoryPostProcessor` que llama a `environment.resolveRequiredPlaceholders(...)` para
  `${DB_URL}`, `${DB_USER}` y `${DB_PASSWORD}`. Falla antes de crear ningún *bean* con
  `IllegalArgumentException: Could not resolve placeholder 'DB_URL' …`.
- **IT** `ProdProfileWithoutDbUrlIT` (al estilo de `StartupFailFastIT`, sin Testcontainers):
  `SpringApplicationBuilder` con perfil `prod`, `--server.port=0` y un `StandardEnvironment` que
  **no** incluye las variables de entorno del sistema (si el desarrollador tiene `DB_URL` exportada
  el test seguiría siendo determinista); aserción: alguna causa contiene `DB_URL`.
- **Alternatives considered**: `EnvironmentPostProcessor` (necesita registro en
  `META-INF/spring.factories` y cambió de paquete en Boot 4; más piezas); `@ConfigurationProperties`
  validadas propias (duplican `spring.datasource.*`); aceptar el mensaje de Hikari (incumple
  AS4.5).

### Tests de P3

- Unitarios sin contexto: `SecurityHeadersFilterTest`, `RequestBodyLimitFilterTest`
  (`MockHttpServletRequest`; 65 536 pasa, 65 537 con `Content-Length` → 413 sin leer, *chunked*
  simulado con longitud −1 → 413 y ≤ límite → la cadena recibe los mismos bytes).
- Integración con Tomcat real: `RequestLimitsIT` (`@SpringBootTest(RANDOM_PORT)` + Testcontainers,
  como las IT existentes) con `java.net.http.HttpClient`: `BodyPublishers.ofInputStream` envía
  *chunked* de verdad. Casos: `nosniff` en éxito, error del contrato y actuator; 65 536 → no 413;
  65 537 con `Content-Length` → 413 + formato + `X-Trace-Id` = `traceId`; 65 537 *chunked* → igual;
  `GET` con 100 KB → 413; `Origin` no permitido + 100 KB → 413 (orden fijado en R7).

### Smoke test (FR-020)

`scripts/smoke-test.sh`, `set -euo pipefail`, `BASE_URL` (por defecto `http://localhost:5271`),
`curl` + `jq`, función `step <nombre>` que imprime el paso y sale con ≠ 0 y el nombre en el primer
fallo. Pasos: *readiness* `UP` → `GET /api/v1/catalog/stores` (toma una tienda real) →
`GET /api/v1/inventory/CL-01-GR` (stock > 0) → `GET /api/v1/cart` (extrae `ts_session` del
`Set-Cookie` y comprueba `Secure`) → `POST /api/v1/orders` con `Cookie: ts_session=…` explícita →
`GET /api/v1/orders/{id}` con la misma cookie. La cookie se envía como cabecera, no con el *jar* de
`curl`, para no depender de si `curl` acepta cookies `Secure` sobre `http://localhost`. Ante 409
`OUT_OF_STOCK` imprime cómo restaurar con `scripts/reset-demo-stock.sh`. La forma exacta de
`OrderPayload` se toma de `specs/004-inventario-pedidos/contracts/orders-api.md` en la
implementación (no se inventa aquí).

### CI (FR-021)

- **Decision** (aprobada por el dueño): añadir al job `build` existente un paso **Image** después
  de *Package*: `docker build -t tractor-store-backend:ci .` y una comprobación del tamaño por suma
  de capas (`docker history --human=false`) < 300 000 000 bytes, independiente del almacén de
  imágenes del *runner*. Con `timeout-minutes: 10` y Maven sin `-q` (R3). Sin `push` (eso es de la
  007\*). El smoke test **no** entra en el CI: queda como paso manual documentado de la demo.
- **Cuánto suma al job** (R3): en local, en frío, ≈ 70 s sin contar la descarga de imágenes.
  En el *runner* (`ubuntu-latest`, 4 vCPU, sin caché de BuildKit ni de `~/.m2` dentro de Docker)
  se añaden la descarga de las tres bases (~420 MB comprimidos: `21-jdk` 230 MB, `21-jdk-alpine`
  188 MB, `alpine` 4 MB) y una CPU más lenta. **Estimación: +1,5 a 3 min por ejecución.** Es una
  estimación, no una medida del CI; se confirma con el primer run del PR y se anota en
  `docs/demo-local.md`. Ojo: el build en frío real fue de 305 s en local (R3, T007), así que en el
  *runner* sin caché el paso puede superar los 3 min; el `timeout-minutes: 10` sigue cubriéndolo.
- **Medida real del CI (2026-12-04, [run 47423824081](https://github.com/JesusJs/the-tractor-store-backend-java/actions/runs/47423824081) del PR #17)**: paso Image **1 min 07 s**
  (21:00:33 → 21:01:40 UTC). Job `build` **3 min 56 s** frente a **2 min 28 s** del último run de
  `main` ([run 47377020360](https://github.com/JesusJs/the-tractor-store-backend-java/actions/runs/47377020360)): **+1 min 28 s** con el paso Image (la diferencia frente a los 67 s del paso es
  variación del resto del job). Dentro de la estimación y por debajo de ~3 min, así que **no se
  añade caché de Maven** (ver la subsección siguiente). Anotado en `docs/demo-local.md`.
- **Rationale**: la constitución (Flujo de desarrollo) y `docs/requisitos.md` ya describen el CI
  como "… → build → … → imagen"; hoy el paso no existe. Dentro del job `build` no cambia el nombre
  del check obligatorio del *ruleset*.
- **Alternatives considered**: job aparte `image` (otro check que habría que añadir al *ruleset*,
  cambio de infraestructura que exige confirmación); smoke test en CI con compose (más minutos y
  fragilidad; aporta poco frente a `RequestLimitsIT` + IT existentes).

### Caché de Maven en el paso Image (decisión de la implementación, 2026-12-04)

- **Pregunta**: ¿cachear las dependencias de Maven del `docker build` del CI, dados los 305 s del
  build en frío local (R3, T007)?
- **Hechos**:
  - El `Dockerfile` ya usa `RUN --mount=type=cache,target=/root/.m2`. En un *runner* efímero esa
    caché empieza vacía en cada ejecución: BuildKit no la persiste entre *runners*.
  - La caché de capas de Actions (`docker/build-push-action` con `cache-from/cache-to: type=gha`)
    **no** exporta los *cache mounts*. Con un `pom.xml` sin cambios, la capa de `go-offline` se
    reutilizaría, pero las dependencias viven en el *mount* y no en la capa. Al cambiar el código,
    `package` arrancaría con `/root/.m2` vacío y volvería a descargarlo todo. Solo ayuda en los
    *runs* sin cambios de código, que son justo los que menos importan.
  - Para exportar el *mount* hace falta una acción de terceros
    (`reproducible-containers/buildkit-cache-dance`). Eso añade superficie de cadena de suministro
    en el job que corre con el check obligatorio `build`.
  - De los 305 s, 236 s fueron la descarga desde Maven Central con la red de este equipo; el
    prototipo de R3 bajó lo mismo en 44 s. Los *runners* de GitHub suelen descargar de Maven
    Central bastante más rápido que una red doméstica (práctica común, no medido aquí).
- **Decision**: **sin caché adicional** en la 006\*. El paso Image es un `docker build` igual al
  local, con `timeout-minutes: 10`. **Estimación del paso**: unos 2–4 min. Se compone de unos
  20–40 s para descargar las tres bases (~420 MB comprimidos), unos 60–120 s de `go-offline` y unos
  60 s entre `package`, `jdeps`/`jlink` y la exportación. Es una estimación, no una medida: el
  primer *run* del PR la confirma y se anota en `docs/demo-local.md` (T028).
- **Si el primer run supera ~5 min**: reutilizar el `~/.m2` del *runner*, que `setup-java` ya
  restaura y que los pasos anteriores llenan, como contexto de construcción con nombre
  (`docker build --build-context m2=$HOME/.m2` y `RUN --mount=type=bind,from=m2,…`). Así no hace
  falta ninguna acción nueva. Exige que el `Dockerfile` tenga un valor por defecto para ese
  contexto en el build local. Encaja mejor en la 007\*, cuando la imagen se publique en ACR y el
  tiempo del CD importe.
- **Alternatives considered**: `type=gha` con `build-push-action` (no cubre el *mount*; ver
  arriba); `buildkit-cache-dance` (acción de terceros en el check obligatorio); copiar el jar
  del *runner* a la imagen (rompe "sin Java ni Maven en el anfitrión" del build local, SC-001, y
  haría distintos el `Dockerfile` del CI y el local).

## R10 — Cookie `Secure` sobre `http://localhost` y `forward-headers-strategy` (FR-009, FR-011)

- Chrome y Firefox tratan `http://localhost` como contexto seguro y aceptan cookies `Secure`
  (práctica común documentada por los navegadores; verificado en esta demo con un navegador Chromium en T013 y T031: el pedido desde el front llega a la página de gracias sin *override*). Front
  (`localhost:4200`) y API (`localhost:5271`) son el mismo *site*, así que `SameSite=Lax` no
  bloquea. Se mantiene la cookie de `prod` y se verifica con el pedido desde el front
  (quickstart §5). Si falla, el *override* `TRACTORSTORE_SESSION_SECURECOOKIE=false` (*relaxed binding* de
  `tractorstore.session.secure-cookie`: sin guion) va solo en el
  servicio `app` de compose, con comentario que cite el fallo (FR-011).
- `forward-headers-strategy: framework` confía en `X-Forwarded-*`. Sin proxy delante, un cliente
  podría falsearlas; es aceptable **solo** porque el puerto se publica en *loopback*. Se escribe en
  `docs/demo-local.md` (FR-009).
