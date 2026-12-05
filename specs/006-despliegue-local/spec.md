# Feature Specification: Despliegue local con Docker (plan B de la 006\*)

**Feature Branch**: `006-despliegue-local`

**Created**: 2026-12-03

**Status**: Implemented (2026-12-04; review en `review.md`)

**Input**: User description: "@docs/prompts/specify-006-despliegue.md — Funcionalidad despliegue, plan B (spec 006\*, issue #8; fila 006\* `despliegue-azure-esqueleto` de `docs/backlog.md`). Alcance: demo reproducible en local con Docker, sin Azure; la parte Azure (Terraform, ACR, Container Apps, OIDC) queda para una spec posterior y la ADR 0005 no cambia (esto la secuencia, no la sustituye). Como evaluador de la demo quiero levantar backend + PostgreSQL con un solo comando y comprobar que responde, sin instalar Java ni depender de una nube. Como equipo queremos una imagen que sirva también para Azure después (mismo Dockerfile), segura por defecto (no-root, sin secretos) y con un smoke test que diga en segundos si la demo funciona. P1 imagen de la aplicación; P2 demo con compose (incluye I1 de la issue #8 y *graceful shutdown*); P3 robustez de la app (`nosniff` y límite de cuerpo de 64 KB → 413 `PAYLOAD_TOO_LARGE`); P4 pruebas del despliegue (IT de `prod` sin `DB_URL` y `scripts/smoke-test.sh`). Ciclo ligero sin `/speckit-clarify` ni `/speckit-analyze`. Fuera de alcance: todo lo de Azure, límite de frecuencia de `POST /orders`, alcance solo por ingress, mismo origen o `SameSite=None`, I2."

## Clarifications

### Session 2026-12-03

- Q: ¿Cómo se registra la desviación del plan B (requisito "CD: push a main → deploy → smoke
  test" y fecha de la fila 006\*) mientras el mentor no responde en la issue #8? → A: Como
  desviación **temporal** en `docs/requisitos.md`, pendiente de la respuesta del mentor en la
  [issue #8](https://github.com/JesusJs/the-tractor-store-backend-java/issues/8), con el enlace;
  se implementa sin esperar (FR-024). (**respondida el 2026-12-03**: [el plan B basta](https://github.com/JesusJs/the-tractor-store-backend-java/issues/8#issuecomment-7393819600); decisión registrada en `docs/requisitos.md`). La presentación es la semana siguiente, no el 2026-12-03.
- Q: ¿En qué puerto se publica la app en la demo? → A: El front llama a `http://localhost:5271`
  (`packages/shared-catalog/src/lib/tokens.ts`, que no se modifica) y en el equipo del autor el
  8080 lo ocupa Burp Suite: la demo publica la app en `127.0.0.1:5271` (mapeo
  `127.0.0.1:5271:8080` o `server.port=5271` en el contenedor; lo decide el plan). El smoke test
  usa por defecto `http://localhost:5271`. El origen CORS de la demo es `http://localhost:4200`.
- Q: ¿Se aceptan el resto de supuestos de la sección Assumptions? → A: Sí.
- Q: (plan) ¿Añadir `PAYLOAD_TOO_LARGE` y los filtros de `nosniff` y tamaño a `shared` exige ADR?
  → A: Sí. El principio I prohíbe un código de error fuera del contrato sin una ADR previa (como
  `NOT_FOUND` y `METHOD_NOT_ALLOWED` en la ADR 0008) y el principio II enumera lo que admite
  `shared`. Se corrige el supuesto anterior ("no exige ADR"): la ADR 0012 y la constitución 1.4.0
  van antes del código (tarea T002 del plan).
- Q: (plan) ¿En qué interfaces se publica la app? → A: En las dos de *loopback*:
  `127.0.0.1:5271:8080` y `[::1]:5271:8080`, para que `localhost` llegue a la app aunque se
  resuelva primero a `::1`. FR-009 y AS2.3 pasan a "solo interfaces de *loopback* (127.0.0.1 y
  ::1)".

### Session 2026-12-04

- Q: ¿Qué decidió el mentor en la issue #8 sobre el plan B? → A: ([comentario del 2026-12-03](https://github.com/JesusJs/the-tractor-store-backend-java/issues/8#issuecomment-7393819600))
  El plan B (Docker + compose, demo local) basta por ahora y cuenta para B12. C05 (despliegue del
  back con URL pública en un proveedor) solo es requisito del «Aprobado», no del «Aprobado con
  condiciones». FR-024 deja de ser temporal: la fila de `docs/requisitos.md` registra la decisión
  del mentor con el enlace. La fila 007\* `despliegue-azure` de `docs/backlog.md` queda
  condicionada a ir a por el «Aprobado», **sin fecha comprometida** (sustituye a la fecha
  provisional 2026-12-15 de FR-023 y SC-006).

## Contexto *(spec técnica)*

Es una spec de entrega y operación: sus "usuarios" son el evaluador de la demo y el equipo. Por eso
nombra herramientas (Docker, compose, `curl`) que en una spec de producto serían detalles de
implementación: son el propio entregable. Lo que no fija (imagen base, cómo se hace el
`HEALTHCHECK`, si el CI construye la imagen) lo decide y mide el plan.

Fuentes, en este orden: `docs/requisitos.md` (Dockerfile multi-stage, no-root, imagen < 300 MB),
fila 006\* de `docs/backlog.md`, issue #8 (cuerpo y comentario I1), ADR 0005, ADR 0004,
`docs/api-contract.md` §Error único y la constitución (principios VI y VIII).

Hechos comprobados en el repositorio (no se duplican, se reutilizan):

| Pieza | Qué hay hoy |
|---|---|
| `compose.yaml` | Proyecto `tractor-store-java`; servicio `postgres` (17.12) sin perfil, publicado en `127.0.0.1:${DB_PORT:-5432}`, con *healthcheck* `pg_isready` y volumen `tractor-pgdata` |
| `.env.example` | Valores públicos de desarrollo (`DB_NAME`, `DB_USER`, `DB_PASSWORD` = `tractor`); `.env` ignorado por git |
| `application.yml` | *Probes* activadas; grupo `readiness` = `readinessState,db`; Hikari con `connection-timeout` 5 s; `republish-outstanding-events-on-restart: true` (solo seguro con una réplica); CORS por `CORS_ALLOWED_ORIGINS` |
| `application-prod.yml` | `DB_URL`, `DB_USER`, `DB_PASSWORD` sin valores por defecto; `forward-headers-strategy: framework`; `secure-cookie: true` |
| Tests | `StartupFailFastIT` (sin BD alcanzable no arranca) y `ReadinessWhenDatabaseDownIT` |
| Scripts | `scripts/reset-demo-stock.sh` restaura el stock sembrado por `V4` en la BD local |
| Dataset | Tiendas `store-a`, `store-b`, `store-c`…; SKUs con stock 10 (p. ej. `CL-01-GR`) y al menos uno a 0 (`CL-01-GY`) |

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Imagen de la aplicación (Priority: P1)

El equipo construye una imagen de contenedor de la aplicación a partir del repositorio, sin tener
Java ni Maven instalados en la máquina, y obtiene una imagen pequeña, que corre sin privilegios de
administrador, que no contiene ningún secreto y que informa por sí misma de si está lista para
recibir tráfico. Es la misma imagen que la spec de Azure publicará después.

**Why this priority**: sin imagen no hay demo con compose ni despliegue en Azure; es la base de
todo lo demás y se puede comprobar sola.

**Independent Test**: construir la imagen desde un clon limpio; medir su tamaño; arrancarla contra
la BD de `compose.yaml` y comprobar el usuario del proceso, su estado de salud y que se detiene de
forma ordenada al pedírselo.

**Acceptance Scenarios**:

1. **Given** un clon limpio del repositorio y Docker disponible, **When** se construye la imagen,
   **Then** la construcción termina sin usar un Java o Maven del anfitrión y el listado de
   imágenes muestra un tamaño inferior a 300 MB.
2. **Given** la imagen arrancada, **When** se consulta el usuario del proceso de la aplicación,
   **Then** su UID es distinto de 0 y es un valor fijo conocido.
3. **Given** la imagen arrancada con una BD alcanzable, **When** la aplicación termina de
   arrancar, **Then** el estado de salud del contenedor pasa a `healthy` usando la comprobación de
   *readiness*; **And** con la BD caída pasa a `unhealthy`.
4. **Given** un repositorio local con `.env`, `target/` y `.git/`, **When** se construye la imagen,
   **Then** ninguno de ellos forma parte del contexto de construcción ni de la imagen.
5. **Given** la aplicación en marcha dentro del contenedor, **When** el contenedor recibe la
   señal de parada, **Then** la recibe el proceso de la aplicación (no un *shell* intermedio) y
   este inicia su apagado ordenado.

---

### User Story 2 - Demo con un solo comando (Priority: P2)

El evaluador de la demo ejecuta un único comando y obtiene backend y PostgreSQL en marcha, con el
dataset migrado y la aplicación sana, accesible solo desde su propia máquina. El front, servido en
`localhost`, completa un pedido de principio a fin contra ese backend. El flujo de desarrollo
actual (`docker compose up -d postgres` y la app con el perfil `dev`) no cambia.

**Why this priority**: es el plan B de la presentación (la semana siguiente al 2026-12-03; fila
006\*, issue #8); depende de la imagen de P1.

**Independent Test**: desde un estado sin contenedores, arrancar la demo con el comando
documentado, esperar a que `app` esté `healthy`, completar un pedido desde el front y comprobar
que `docker compose up -d postgres` sigue levantando solo PostgreSQL.

**Acceptance Scenarios**:

1. **Given** Docker en marcha y ningún contenedor del proyecto, **When** se ejecuta
   `docker compose --profile demo up -d --build`, **Then** `postgres` y `app` arrancan, `app`
   espera a que `postgres` esté sano y queda `healthy`.
2. **Given** el flujo `dev`, **When** se ejecuta `docker compose up -d postgres`, **Then** solo
   arranca PostgreSQL, igual que antes de esta spec.
3. **Given** la demo en marcha, **When** se inspeccionan los puertos publicados, **Then** la
   aplicación solo escucha en las interfaces de *loopback* del anfitrión (`127.0.0.1:5271` y
   `[::1]:5271`).
4. **Given** la demo en marcha y el front sin cambios en `http://localhost:4200` (que llama a la
   API en `http://localhost:5271`) con ese origen declarado como permitido, **When** un visitante
   completa un pedido, **Then** llega a la página de
   gracias con su recibo (sin 404), usando la cookie `ts_session` tal como la configura `prod`.
5. **Given** un pedido recién confirmado cuyo evento `OrderPlaced` aún se está procesando,
   **When** se detiene la demo con `docker compose stop`, **Then** la aplicación espera a que la
   tarea en curso termine (hasta el periodo de espera configurado) antes de salir, y el periodo
   de gracia del contenedor es mayor que esa espera.
6. **Given** el repositorio sin `.env`, **When** se arranca la demo, **Then** funciona con los
   valores públicos de desarrollo y ningún valor secreto queda escrito en el repositorio.

---

### User Story 3 - Robustez de las respuestas (Priority: P3)

Como no hay un *ingress* delante en la demo local, la propia aplicación evita que el navegador
reinterprete el tipo de contenido de sus respuestas y rechaza los cuerpos de petición demasiado
grandes con el formato de error único del contrato.

**Why this priority**: endurece la app (trasladado desde el *ingress* de Azure, fila 006\*) pero
la demo funciona sin ello.

**Independent Test**: con tests automáticos, pedir una respuesta de éxito, una de error y una de
actuator y comprobar la cabecera; enviar cuerpos de 64 KB y de 64 KB + 1 byte, con y sin
`Content-Length`, y comprobar la respuesta.

**Acceptance Scenarios**:

1. **Given** cualquier petición (éxito, error del contrato o actuator), **When** la aplicación
   responde, **Then** la respuesta incluye `X-Content-Type-Options: nosniff`.
2. **Given** una petición con un cuerpo de exactamente 64 KB, **When** llega a la aplicación,
   **Then** no se rechaza por tamaño.
3. **Given** una petición con un cuerpo mayor de 64 KB y `Content-Length`, **When** llega a la
   aplicación, **Then** responde 413 con `code` `PAYLOAD_TOO_LARGE`, el formato de error único
   (`code`, `message`, `traceId`, sin `details`) y la cabecera `X-Trace-Id` igual al `traceId`
   del cuerpo.
4. **Given** una petición mayor de 64 KB enviada por trozos (sin `Content-Length`), **When** llega
   a la aplicación, **Then** obtiene la misma respuesta 413 `PAYLOAD_TOO_LARGE`.
5. **Given** que el rechazo por tamaño ocurre antes de llegar a los controladores, **When** se
   responde, **Then** el formato y las cabeceras son los mismos que en el escenario 3.

---

### User Story 4 - Pruebas del despliegue (Priority: P4)

El equipo sabe en segundos si la demo funciona de punta a punta con un script de humo, y el build
garantiza que el perfil `prod` se niega a arrancar si falta la URL de la BD, nombrando la variable
que falta.

**Why this priority**: verifica P1–P3 y cierra una deuda diferida desde la 001 (FR-012, review
001 #11).

**Independent Test**: ejecutar el script contra la demo en marcha (sale 0) y contra una URL sin
servidor (sale ≠ 0 diciendo qué paso falló); ejecutar `./mvnw verify` y ver la IT nueva en verde.

**Acceptance Scenarios**:

1. **Given** la demo en marcha con stock disponible, **When** se ejecuta
   `scripts/smoke-test.sh`, **Then** recorre en orden *readiness* `UP`, un endpoint de catálogo,
   el stock de un SKU real, `GET /cart` (obtiene `ts_session`), `POST /orders` con esa cookie y
   `GET /orders/{id}` con el recibo, y sale con código 0.
2. **Given** la demo en marcha, **When** el script obtiene la cookie de `GET /cart`, **Then**
   comprueba que el `Set-Cookie` lleva el atributo `Secure` y que el pedido creado con esa cookie
   se puede consultar con ella (misma sesión).
3. **Given** cualquier paso que falle (servidor caído, código HTTP inesperado, campo ausente),
   **When** se ejecuta el script, **Then** termina en ese paso con código ≠ 0 y un mensaje que
   nombra el paso.
4. **Given** una URL distinta de la de por defecto en `BASE_URL`, **When** se ejecuta el script,
   **Then** la usa en todas las llamadas.
5. **Given** el perfil `prod` sin `DB_URL` en el entorno, **When** se intenta arrancar el
   contexto, **Then** no arranca y la causa del fallo nombra `DB_URL`, sin necesitar una BD real
   ni Testcontainers.

---

### Edge Cases

- Stock agotado por ejecuciones repetidas del script de humo: cada ejecución descuenta stock; el
  script indica cómo restaurarlo (`scripts/reset-demo-stock.sh`) cuando el pedido falla por
  `OUT_OF_STOCK`, en lugar de dar un fallo opaco.
- Puerto 5432 del anfitrión ocupado: la demo respeta `DB_PORT` igual que el flujo `dev`; la app
  dentro de compose se conecta a `postgres` por la red interna, no por el puerto publicado.
- Puerto de la aplicación ocupado en el anfitrión: el arranque falla de forma visible. El 8080
  no se usa en el anfitrión (lo ocupa Burp Suite en el equipo del autor); la demo publica en 5271
  porque es el puerto que el front tiene fijo.
- `localhost` resuelto primero a `::1`: el front y el smoke test llaman a
  `http://localhost:5271`; la app se publica también en `[::1]:5271`, así que llegan sin depender
  de que el cliente recurra a IPv4 (Clarifications, sesión del plan). En un anfitrión sin IPv6 en
  *loopback* ese mapeo impide arrancar el contenedor; la demo lo documenta.
- Arranque de `app` antes de que `postgres` acepte conexiones: no ocurre porque espera a su
  *healthcheck*; si la BD cae después, *readiness* pasa a `DOWN` y el contenedor a `unhealthy`.
- Imagen construida sin herramientas HTTP en la base: el `HEALTHCHECK` no puede depender de una
  herramienta ausente (lo resuelve y mide el plan).
- Cookie `Secure` servida por `http://localhost`: se mantiene la de `prod`; solo si el smoke test
  o el pedido desde el front fallan se sobrescribe en el servicio de la demo (nunca en `prod`), con
  un comentario que cite el fallo observado.
- Varias réplicas de `app`: prohibidas en la demo (la republicación de eventos al arrancar solo es
  segura con una).
- Cuerpo grande en un método sin cuerpo esperado (p. ej. `GET` con cuerpo de 100 KB): también 413.
- Cuerpo mayor de 64 KB con un `Origin` no permitido: el contrato ya excepciona el 403 de CORS; el
  plan fija cuál de los dos rechazos se aplica primero y lo prueba.

## Requirements *(mandatory)*

### Functional Requirements

**Imagen (P1)**

- **FR-001**: El repositorio MUST incluir un `Dockerfile` multi-stage: una etapa de construcción
  con el Maven wrapper (empaquetado sin tests, aprovechando la caché de dependencias por capas) y
  una etapa de ejecución con solo un JRE 21, sin JDK ni Maven.
- **FR-002**: La imagen MUST ejecutar la aplicación con un usuario no-root de UID fijo y MUST
  arrancarla en forma *exec*, de modo que el proceso Java sea el PID 1 y reciba `SIGTERM`.
- **FR-003**: La imagen MUST medir menos de 300 MB según `docker image ls` (requisito, no
  objetivo). El plan MUST comparar las bases candidatas, elegir y anotar el tamaño real.
- **FR-004**: La imagen MUST declarar un `HEALTHCHECK` contra `/actuator/health/readiness`; el
  mecanismo elegido MUST mantener la imagen por debajo de 300 MB y el plan MUST anotar su medida.
- **FR-005**: Un `.dockerignore` MUST excluir del contexto de construcción al menos `target/`,
  `.git/`, `.env` y ficheros equivalentes; ningún secreto ni `.env` MUST entrar en la imagen.

**Demo con compose (P2)**

- **FR-006**: `compose.yaml` MUST añadir un servicio `app` con el perfil `demo`; `postgres` MUST
  seguir sin perfil. La demo MUST arrancar con `docker compose --profile demo up -d --build`.
- **FR-007**: `app` MUST esperar a que `postgres` esté sano antes de arrancar.
- **FR-008**: `app` MUST correr con el perfil Spring `prod` y toda su configuración por variables
  de entorno (`DB_URL`, `DB_USER`, `DB_PASSWORD`, `CORS_ALLOWED_ORIGINS`…), con los valores
  públicos de `.env.example` como valores por defecto; MUST NOT añadirse secretos al repositorio.
- **FR-009**: `app` MUST publicarse solo en interfaces de *loopback* del anfitrión (`127.0.0.1`
  y `::1`), en el puerto 5271 que el front tiene fijo (mapeo de puertos; decidido en el plan). El
  documento de la demo MUST dejar escrito que `forward-headers-strategy: framework` sin proxy
  delante solo es aceptable por ese motivo.
- **FR-010**: `CORS_ALLOWED_ORIGINS` de la demo MUST valer por defecto `http://localhost:4200`, el
  origen exacto del front (sin comodines).
- **FR-011**: La cookie `ts_session` MUST mantener la configuración de `prod` (`Secure`). Solo si
  el smoke test o el pedido desde el front fallan por ello, el servicio de la demo MAY sobrescribir
  `secure-cookie`, nunca en `application-prod.yml`, con un comentario que cite el fallo.
- **FR-012**: El servicio `app` MUST ejecutarse con una sola réplica (I1 de la issue #8).
- **FR-013**: Al apagarse, la aplicación MUST esperar a que terminen las tareas asíncronas en curso
  (`spring.task.execution.shutdown.await-termination: true`) durante un periodo de unos 10 s, y el
  periodo de gracia de parada del servicio MUST ser mayor que ese periodo.
- **FR-014**: El apagado ordenado del servidor web MUST quedar activo; el plan MUST verificar con
  la skill `spring-boot-4-notes` si Boot 4.1 lo activa por defecto, anotar la fuente y activarlo
  explícitamente solo si no lo está. No se asume en ningún sentido.

**Robustez (P3)**

- **FR-015**: Toda respuesta HTTP de la aplicación (éxito, error y actuator) MUST incluir
  `X-Content-Type-Options: nosniff`.
- **FR-016**: Las peticiones con un cuerpo mayor de 64 KB MUST rechazarse con 413 y `code`
  `PAYLOAD_TOO_LARGE`, en el formato de error único con `traceId` y la cabecera `X-Trace-Id`, tanto
  con `Content-Length` como con cuerpo por trozos, y aunque el rechazo ocurra antes de los
  controladores.
- **FR-017**: `docs/api-contract.md` §Error único MUST añadir la fila 413 `PAYLOAD_TOO_LARGE`.
- **FR-018**: FR-015 y FR-016 MUST implementarse en el módulo `shared` (`infrastructure`), sin
  entidades ni tablas (ADR 0009), y MUST tener tests.

**Pruebas del despliegue (P4)**

- **FR-019**: Un test de integración MUST comprobar que el contexto con el perfil `prod` y sin
  `DB_URL` no arranca y que la causa nombra `DB_URL`, sin Testcontainers (al estilo de
  `StartupFailFastIT`).
- **FR-020**: `scripts/smoke-test.sh` MUST empezar con `set -euo pipefail`, leer `BASE_URL`
  (por defecto `http://localhost:5271`), usar `curl` y `jq`, recorrer los pasos de la Historia 4
  con un SKU y una tienda reales del dataset, comprobar el `Secure` de la cookie y salir con código
  ≠ 0 en el primer fallo nombrando el paso.
- **FR-021**: La IT de FR-019 y los tests de P3 MUST ejecutarse en `./mvnw verify` y en el CI
  actual sin romper el job `build` ni el Quality Gate (ADR 0010). Construir la imagen y ejecutar el
  smoke test MUST documentarse como pasos manuales de la demo; incluirlos en el CI lo decide el
  plan.

**Documentación y backlog**

- **FR-022**: La fila 006\* de `docs/backlog.md` MUST pasar a `despliegue-local` (plan B, esta
  spec) y anotar que el límite de cuerpo de 64 KB y `nosniff` pasan del *ingress* a la app.
- **FR-023**: `docs/backlog.md` MUST añadir la fila **007\*** `despliegue-azure` con Terraform,
  ACR, Container Apps, PostgreSQL Flexible, Log Analytics, OIDC, URL pública, CD con smoke test en
  Azure, límite de frecuencia de `POST /orders`, comprobación de alcance solo por el *ingress*
  (anotada en la ADR 0005, review 001 #20) y mismo origen o `SameSite=None; Secure` (A04); con
  la condición de ir a por el «Aprobado» y sin fecha comprometida (Clarifications 2026-12-04; antes,
  fecha provisional 2026-12-15), y actualizar
  la nota del asterisco (009 y 010 pasarían a 008\* y 009\*).
- **FR-024**: La desviación de `docs/requisitos.md` ("CD: push a main → deploy → smoke test") y de
  la fecha de la fila 006\* MUST registrarse en `docs/requisitos.md`, antes de tocar código, como
  desviación **temporal** pendiente de la respuesta del mentor en la
  [issue #8](https://github.com/JesusJs/the-tractor-store-backend-java/issues/8), con el enlace;
  cuando responda, la fila se actualiza con su decisión (**respondida el 2026-12-03**: [el plan B basta](https://github.com/JesusJs/the-tractor-store-backend-java/issues/8#issuecomment-7393819600); decisión registrada en `docs/requisitos.md`).
- **FR-025**: Un documento de la demo MUST explicar cómo arrancarla, comprobarla (smoke test),
  restaurar el stock y pararla.

### Key Entities

- **Imagen de la aplicación**: artefacto construido desde el repositorio; atributos verificables:
  tamaño, UID del usuario, comprobación de salud, ausencia de secretos.
- **Servicio de demo `app`**: instancia única de la imagen con el perfil `prod`, configurada solo
  por entorno, publicada en *loopback*, dependiente de `postgres`.
- **Error `PAYLOAD_TOO_LARGE`**: nuevo código del formato de error único para el status 413.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Desde un clon limpio, `docker compose --profile demo up -d --build` deja `app` en
  `healthy`, la app responde en `http://localhost:5271` y `scripts/smoke-test.sh` (sin
  `BASE_URL`) sale con 0, sin instalar Java ni Maven en el anfitrión.
- **SC-002**: Con la demo ya construida y en marcha, el smoke test completa todos sus pasos en
  menos de 10 segundos.
- **SC-003**: `docker image ls` muestra la imagen por debajo de 300 MB y
  `docker compose exec app id -u` devuelve un valor distinto de 0.
- **SC-004**: `./mvnw verify` termina en verde con la IT de `prod` sin `DB_URL` y los tests de
  `nosniff` y 64 KB (413 `PAYLOAD_TOO_LARGE`, documentado en `docs/api-contract.md`).
- **SC-005**: El smoke test confirma la cookie `Secure` de `prod` sobre `http://localhost` y un
  pedido completo desde el front sin cambios (`http://localhost:4200` → API en
  `http://localhost:5271`) llega a la página de gracias (o, si falló, el override de la demo
  está justificado con el fallo citado).
- **SC-006**: `docs/backlog.md` muestra la fila 006\* actualizada y la fila 007\*
  `despliegue-azure` condicionada a ir a por el «Aprobado», sin fecha comprometida.
- **SC-007**: `gitleaks` y el Quality Gate del PR en verde; ningún secreto nuevo en el repositorio
  ni en la imagen.
- **SC-008**: `docker compose up -d postgres` sigue arrancando solo PostgreSQL (flujo `dev` sin
  cambios).

## Assumptions

- 64 KB = 65 536 bytes; un cuerpo de exactamente ese tamaño se acepta y uno de 65 537 se rechaza.
- El límite de cuerpo aplica a toda petición con cuerpo, sea cual sea el método o la ruta.
- `PAYLOAD_TOO_LARGE` lo decidió el dueño del proyecto; añadir una fila de error no cambia ninguno
  de los 9 endpoints ni afecta al front (convierte cualquier error en uno genérico). **Corregido en
  el plan**: sí exige ADR (principio I); la registra la ADR 0012 antes del código (Clarifications).
- El origen del front en la demo es `http://localhost:4200` (shell de Nx; confirmado en la
  sesión 2026-12-03); si cambia, basta con `CORS_ALLOWED_ORIGINS` sin tocar ficheros versionados.
- La API de la demo está en `127.0.0.1:5271` y `[::1]:5271`, el puerto fijo del front
  (`tokens.ts`); coincide con el `BASE_URL` por defecto del smoke test (`http://localhost:5271`).
- La demo comparte con el flujo `dev` el servicio `postgres` y su volumen, de modo que
  `scripts/reset-demo-stock.sh` restaura también el stock de la demo.
- Front (`localhost:4200`) y API (`localhost:5271`) son el mismo *site* (`localhost`), así que
  `SameSite=Lax` no impide enviar la cookie; que el navegador acepte `Secure` sobre
  `http://localhost` se verifica, no se asume (FR-011).
- La ADR 0005 no cambia: esta spec secuencia el despliegue (local primero, Azure en la 007\*).
- I2 (deduplicar `OrderPlaced` por `orderId`) no aplica mientras la notificación sea una línea de
  log.

## Fuera de alcance

- Terraform, ACR, Container Apps, PostgreSQL Flexible, Log Analytics, OIDC, URL pública y CD con
  smoke test en Azure (ADR 0005; criterio de cierre de la issue #8) → fila 007\*.
- Límite de frecuencia de `POST /orders`, comprobar que el contenedor solo es alcanzable por el
  *ingress* (review 001 #20) y mismo origen o `SameSite=None; Secure` (A04) → fila 007\*.
- I2 (deduplicación de `OrderPlaced`).
- Cambios en el front.
