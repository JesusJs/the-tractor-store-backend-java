Funcionalidad: **despliegue, plan B** (spec 006\*, issue #8; fila 006\* `despliegue-azure-esqueleto` de
`docs/backlog.md`). Alcance de esta spec: **demo reproducible en local con Docker, sin Azure**. La parte
Azure de la fila (Terraform, ACR, Container Apps, OIDC) queda para una spec posterior; la ADR 0005 no
cambia (esto la secuencia, no la sustituye).

## Numeración (léelo antes de crear nada)

- La spec se numera **006**, no 005: el 005\* está reservado para `carrito-servidor` (backlog, fila 005\*;
  regla del asterisco en `docs/backlog.md` §notas).
- Spec Kit 1.4.0 (`.specify/init-options.json`: `feature_numbering: sequential`) crea el directorio
  **escaneando `specs/`** y tomando el siguiente libre: hoy el más alto es `004-inventario-pedidos`, así
  que sin indicación crearía `005-…`. No hay hook `before_specify` (no existe `.specify/extensions.yml`),
  por lo que tampoco se crea rama.
- Por tanto: usa `SPECIFY_FEATURE_DIRECTORY=specs/006-despliegue-local` (valor explícito, sin
  autogenerar), comprueba que `.specify/feature.json` queda apuntando a ese directorio y trabaja en la
  rama `006-despliegue-local`, creada a mano desde `main` antes de invocar `/speckit-specify`.

## Qué y por qué

- Como evaluador de la demo (3-dic) quiero levantar backend + PostgreSQL con un solo comando y
  comprobar que responde, sin instalar Java ni depender de una nube.
- Como equipo queremos una imagen que sirva también para Azure después (mismo Dockerfile), segura por
  defecto (no-root, sin secretos) y con un smoke test que diga en segundos si la demo funciona.
- Ciclo ligero (spec técnica): `/speckit-specify` → `/speckit-plan` → `/speckit-tasks` →
  `/speckit-implement`, **sin** `/speckit-clarify` ni `/speckit-analyze`. Lo que no esté claro va como
  `[NEEDS CLARIFICATION]` en la spec; no lo inventes.

## Fuente de verdad (léela antes de escribir la spec)

1. `docs/requisitos.md` (Dockerfile multi-stage, no-root, imagen < 300 MB; FR-012 de la 001).
2. `docs/backlog.md` fila 006\* y la issue #8 (cuerpo y comentarios, incluido I1).
3. `docs/adr/0005-despliegue-azure.md`, `docs/adr/0004-api-v1-y-sesion-por-cookie.md` y
   `docs/api-contract.md` (§Error único: `traceId`, `X-Trace-Id`, `MALFORMED_REQUEST` para 4xx de MVC).
4. Lo que ya existe y **no se duplica**: `compose.yaml` (servicio `postgres` con healthcheck, nombre de
   proyecto fijo `tractor-store-java`), `.env.example`, `application.yml` (probes activadas, grupo
   `readiness` = `readinessState,db`, Hikari con timeouts cortos), `application-prod.yml` (todo por
   entorno, `secure-cookie: true`, `forward-headers-strategy: framework`), `StartupFailFastIT` y
   `ReadinessWhenDatabaseDownIT`, `scripts/reset-demo-stock.sh`.
5. Skills `spring-boot-4-notes`, `testing-strategy` y `modular-architecture` (lo nuevo de la app va en
   el módulo `shared`, sin entidades ni tablas: ADR 0009).

## Historias priorizadas

### P1 — Imagen de la aplicación
- `Dockerfile` multi-stage: etapa de build con el Maven wrapper (`./mvnw -B package -DskipTests`,
  aprovechando la caché de dependencias por capas); etapa de runtime con **JRE 21 slim**, sin JDK ni
  Maven.
- Usuario **no-root** con UID fijo; `ENTRYPOINT` en forma *exec* para que Java sea PID 1 y reciba
  `SIGTERM`.
- Imagen **< 300 MB** medida con `docker image ls` (requisito, no objetivo). No está verificado qué base
  cumple: el plan mide las candidatas (Temurin JRE 21 en Ubuntu o Alpine, *layered jar*, o `jlink` si
  hace falta), elige y anota el tamaño real.
- `HEALTHCHECK` contra `/actuator/health/readiness`. Las bases JRE slim pueden no traer `curl` ni
  `wget`: el plan mide las opciones (herramienta del sistema, comprobación en Java, etc.) y elige la
  que mantenga la imagen por debajo de 300 MB; anota la medida.
- `.dockerignore` que excluya `target/`, `.git/`, `.env` y similares (ningún secreto ni `.env` entra en
  la imagen ni en el contexto de build).

### P2 — Demo con compose
- `compose.yaml`: servicio `app` con `profiles: [demo]`; `postgres` sigue **sin** perfil para que
  `docker compose up -d postgres` (flujo `dev` de `CLAUDE.md`) no cambie. Arranque de la demo:
  `docker compose --profile demo up -d --build`.
- `depends_on: postgres: condition: service_healthy`.
- La app corre con el perfil Spring `prod` y toda su configuración por variables de entorno
  (`DB_URL`, `DB_USER`, `DB_PASSWORD`, `CORS_ALLOWED_ORIGINS`…), con los valores públicos de desarrollo de
  `.env.example` como valores por defecto. **Sin secretos en el repo**; puerto publicado solo en
  `127.0.0.1`.
- Decisiones de la demo:
  - Cookie `ts_session`: se **mantiene** la configuración de `prod` (`Secure`) aunque la demo vaya por
    `http://localhost`. Se verifica en el smoke test (la respuesta de `GET /cart` trae `Set-Cookie`
    con `Secure` y el `POST /orders` con esa cookie usa la misma sesión) y con el front en el navegador
    de la demo (el pedido llega a la página de gracias sin 404). **Solo si falla**, se sobrescribe
    `secure-cookie` en el servicio de la demo (nunca en `prod`), con un comentario que cite el fallo.
  - `forward-headers-strategy: framework` sin proxy delante: aceptable solo porque el puerto está en
    loopback; dejarlo escrito.
  - Front y API en orígenes distintos de `localhost`: `CORS_ALLOWED_ORIGINS` con el origen exacto del front.
- I1 (issue #8): una sola réplica de `app` (nada de `deploy.replicas` > 1;
  `republish-outstanding-events-on-restart` solo es seguro así) y
  `spring.task.execution.shutdown.await-termination: true` con un periodo (unos 10 s) que el
  `stop_grace_period` del servicio supere, para que un `docker compose stop` no corte el listener de
  `OrderPlaced` entre `notify()` y la marca de completado.
- *Graceful shutdown* del servidor web: **verificar con la skill `spring-boot-4-notes`** si ya viene
  activado por defecto en Boot 4.1 y anotar la fuente en el plan; si no lo está, activarlo
  (`server.shutdown`). No se asume en ningún sentido.

### P3 — Robustez de la app (de la fila 006\*, aplicado en la app porque no hay ingress)
- Cabecera `X-Content-Type-Options: nosniff` en **toda** respuesta (éxito, error y actuator).
- Límite de cuerpo de **64 KB** en las peticiones: por encima → **413 `PAYLOAD_TOO_LARGE`** (código
  nuevo, decidido por el dueño) con el formato de error único y `X-Trace-Id`. Se añade a
  `docs/api-contract.md` §Error único (fila 413) en esta spec. Si el rechazo ocurre antes de MVC
  (filtro o Tomcat), la respuesta sigue el mismo formato. Cubrir también cuerpos sin
  `Content-Length` (chunked). El front convierte cualquier error en un `Error` genérico, así que el
  código nuevo no le afecta.
- Ambos en `shared` (`infrastructure`), con tests.

### P4 — Pruebas del despliegue
- **IT del perfil `prod` sin `DB_URL`** (FR-012 de la 001, review 001 #11, diferido desde la 003): el
  contexto no arranca y la causa nombra la variable que falta. Sin Testcontainers, al estilo de
  `StartupFailFastIT`.
- **Smoke test** `scripts/smoke-test.sh` (`set -euo pipefail`, `BASE_URL` por variable, por defecto
  `http://127.0.0.1:8080`), con `curl` y `jq`: `/actuator/health/readiness` → `UP`; un endpoint de
  catálogo; `GET /inventory/{sku}`; `GET /cart` para obtener `ts_session`; `POST /orders` con esa
  cookie y `GET /orders/{id}` con el recibo. Sale con código ≠ 0 al primer fallo y dice qué paso falló.
  Usa SKU y tienda reales del dataset (mira las migraciones) y tiene en cuenta que el pedido descuenta
  stock (`scripts/reset-demo-stock.sh`).
- La IT y los tests de P3 entran en `./mvnw verify` y en el CI actual. La construcción de la imagen y el
  smoke test se documentan como pasos manuales de la demo; meterlos en el CI es decisión del plan, sin
  romper el job `build` (Quality Gate obligatorio, ADR 0010).

## Fuera de alcance → fila nueva del backlog

- Terraform, ACR, Container Apps, PostgreSQL Flexible, Log Analytics, OIDC, URL pública y CD con smoke
  test en Azure (ADR 0005; criterio de cierre de la issue #8 con `curl https://<url>/actuator/health`).
- Lo que la fila 006\* liga al ingress de Azure: límite de frecuencia de `POST /orders`, comprobar que el
  contenedor solo es alcanzable por el ingress y anotarlo en la ADR 0005 (review 001 #20), mismo origen
  para front y API o `SameSite=None; Secure` (A04).
- I2 (deduplicar `OrderPlaced` por `orderId`): no aplica mientras la notificación sea una línea de log.

Cambios en `docs/backlog.md` dentro de esta spec:
- Fila 006\*: pasa a `despliegue-local` (plan B, esta spec) y anota que el límite de cuerpo de 64 KB
  **pasa del ingress a la app** (P3 de esta spec), junto con `nosniff`.
- Fila nueva **007\*** `despliegue-azure` con todo lo de la lista anterior salvo I2, fecha provisional
  **2026-12-15, sujeta a la respuesta del mentor en la issue #8**. El número es provisional: si 009 o 010
  se especifican antes, se renumera con la regla del asterisco; actualiza la previsión de esa nota
  (009 y 010 pasarían a 008\* y 009\*).

## Criterios de aceptación mínimos

- `docker compose --profile demo up -d --build` deja `app` en `healthy` y `scripts/smoke-test.sh` sale con 0.
- `docker image ls` muestra la imagen por debajo de 300 MB; `docker compose exec app id -u` ≠ 0.
- `./mvnw verify` en verde con la IT de `prod` sin `DB_URL` y los tests de `nosniff` y 64 KB
  (413 `PAYLOAD_TOO_LARGE`, documentado en `docs/api-contract.md`).
- El smoke test comprueba la cookie `Secure` de `prod` en `http://localhost` y un pedido completo desde
  el front llega a la página de gracias (o, si falló, el override de la demo está justificado).
- `docs/backlog.md`: fila 006\* actualizada y fila 007\* `despliegue-azure` con fecha provisional 2026-12-15.
- `gitleaks` y el Quality Gate del PR en verde; ningún secreto nuevo en el repo.
