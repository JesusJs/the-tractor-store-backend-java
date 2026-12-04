# Contexto de sesión — handoff del backend

Estado a 2026-12-04: en `main` están fusionados los PR #1 (001), #2 (002), #3 (003), #5 (004), #9 (cierre de la 003, 2026-12-01), #11 (continuación de la 004, 2026-12-02) y #14 (C10, 2026-12-02). La spec 006\* `despliegue-local` está en su rama (`006-despliegue-local`). Sirve para que cualquiera (el autor u otra persona) retome el proyecto sin historial previo.
Este documento resume y enlaza; la fuente de verdad sigue siendo la tabla "Fuente de verdad" de `CLAUDE.md`
(constitución, `docs/api-contract.md`, `docs/backlog.md`, `docs/adr/`, `specs/NNN-*/`).

## 1. Qué es

Backend Java 21 / Spring Boot 4.1 (monolito modular con Spring Modulith 2 y hexagonal por módulo) que cumple el
contrato del front Angular de micro-frontends del Tractor Store, **que no cambia**. Repo:
`JesusJs/the-tractor-store-backend-java`. Front: `JesusJs/the-tractore-store` (Nx 20, Module Federation).

## 2. Estado de cada spec

| Spec | Qué entrega | PR | Estado |
|---|---|---|---|
| 001 `esqueleto-modular` | Proyecto Boot 4.1 + Maven, 5 módulos con capas hexagonales, `Modulith.verify()` + ArchUnit, Spotless, compose con Postgres, Actuator, CI (build + gitleaks) | [#1](https://github.com/JesusJs/the-tractor-store-backend-java/pull/1) | Fusionada 2026-11-19 |
| 002 `catalogo` (fusiona persistencia, errores y catálogo) | Flyway V2/V3 con el dataset, JPA, Testcontainers, formato de error único + `traceId`, endpoints de catálogo según el front (ADR 0008), módulo técnico `shared` (ADR 0009), fixtures negativos de ArchUnit | [#2](https://github.com/JesusJs/the-tractor-store-backend-java/pull/2) | Fusionada 2026-11-24 |
| 003 `calidad-sonar` | JaCoCo (unit + IT, 80 % de líneas global), SonarCloud con Quality Gate Sonar way como check obligatorio, `TESTING.md`, Oscar como code owner (ADR 0010) | [#3](https://github.com/JesusJs/the-tractor-store-backend-java/pull/3) | Fusionada 2026-11-25; PR de cierre [#9](https://github.com/JesusJs/the-tractor-store-backend-java/pull/9) fusionado 2026-12-01 |
| 004 `inventario-pedidos` (fusiona inventario, carrito-sesión y pedidos; ADR 0011) | **P1** `GET /inventory/{sku}` y `GET /cart` (crea `ts_session`, carrito vacío: el carrito vive en `localStorage` del front). **P2** `POST /orders` y `GET /orders/{id}` con recibo (IVA 21 % `HALF_UP`), descuento de stock atómico con `UPDATE … WHERE stock >= :qty` y ligado a la sesión. Seed V4, esquema V5 | [#5](https://github.com/JesusJs/the-tractor-store-backend-java/pull/5) | Fusionada 2026-11-26 (aprobada por Oscar); review de Oscar A01–A15 con decisiones en `specs/004-inventario-pedidos/review.md` |
| Continuación de la 004 (misma spec, rama `004-eventos-pedidos`) | Guardas ArchUnit FR-028..FR-030 con fixtures negativas; **P3** `OrderPlaced` con outbox (`spring-modulith-starter-jpa`, V6 del Event Publication Registry) y listener en `notifications`; pulido (Swagger, quickstart completo, SC-007) | [#11](https://github.com/JesusJs/the-tractor-store-backend-java/pull/11) | Fusionada 2026-12-02 (T055–T078 hechas el 2026-11-26); `/review-spec` hecha (C1–C12, decisiones en `review.md`); review de Oscar K1–K10 y N1–N5 (no bloqueantes en la issue #13) |

El PR #4 (`tmp/sc-002-quality-gate`) fue una prueba desechable del Quality Gate de la 003: está cerrado a propósito.

La revisión de la 004 y sus decisiones (corregido / diferido / aceptado) están en `specs/004-inventario-pedidos/review.md`.

## 3. Qué hay en `main`

Specs 001, 002, 003 y la 004 con su continuación (PR #5 y PR #11). Migraciones en `main`: V1–V6 (la 004 trae
inventario, `GET /cart` solo con sesión, con el carrito en `localStorage` del front hasta la spec 005\*, y pedidos;
V4 `inventory_stock`, V5 `order_*`; la continuación, V6 `event_publication`, DDL v2 literal de
Modulith 2.1.1). Las migraciones aplicadas no se editan nunca: siempre una nueva.

## 4. Pendientes priorizados

Fechas del backlog acordadas el 2026-11-26, sujetas a confirmación con el mentor; presentación y cierre el **2026-12-10** (antes 2026-12-03; constitución 1.4.1).

1. **Issues `mentor-condition` abiertas** (compromisos con fecha con el mentor):
   - [#15](https://github.com/JesusJs/the-tractor-store-backend-java/issues/15) (prioridad **alta**, 2026-12-26):
     migrar `SONAR_TOKEN` del token personal (caduca el 2027-01-02) a un usuario técnico con *Execute Analysis*
     solo en este proyecto, en Actions y en Dependabot. Hasta entonces los PR de Dependabot no pasan el análisis
     (`TESTING.md` §Acciones de CI fijadas por SHA).
   - [#12](https://github.com/JesusJs/the-tractor-store-backend-java/issues/12) (2026-12-03, vencida; por
     replanificar con el mentor): no bloqueantes de la review del PR #9 (S1, J2, J6, J9–J11, J13–J15, regla de estados
     efímeros), una casilla por punto.
   - [#13](https://github.com/JesusJs/the-tractor-store-backend-java/issues/13) (2026-12-03, vencida; por
     replanificar con el mentor): no bloqueantes de la review del PR #11 (K2–K10, N3–N5).
2. **005\* `carrito-servidor`** (2026-12-08, sujeta a confirmación con el mentor; antes 2026-12-01; A01): los 4
   endpoints de la guía con `ts_session`, precio real de la variante y stock. Solo backend: el `CartService` del
   front queda fuera ([decisión del mentor en la issue #7](https://github.com/JesusJs/the-tractor-store-backend-java/issues/7#issuecomment-7393819217)). Hasta entonces, en la demo solo
   SKUs con el precio "desde" (`specs/004-inventario-pedidos/quickstart.md` §5.1).
3. **006\* `despliegue-local`** (2026-12-10; plan B por la [decisión del mentor en la issue #8](https://github.com/JesusJs/the-tractor-store-backend-java/issues/8#issuecomment-7393819600)): imagen
   no-root, demo de un comando con `docker compose --profile demo`, `nosniff` y 64 KB en la app (ADR 0012), IT de
   `prod` sin `DB_URL`, smoke test y paso Image en la CI ([`docs/demo-local.md`](demo-local.md)). La parte Azure
   (Terraform, OIDC, mismo origen, límite de frecuencia) es la **007\* `despliegue-azure`**, sin fecha: solo si se
   va a por el «Aprobado».
4. **Issues del front** (repo del front):
   - El botón "Add to cart" sigue activo con "Out of stock": en
     `packages/mfe-decide/src/app/remote-entry/entry.component.html` el `[disabled]` solo mira
     `isAddingToCart() || !selectedVariant()`, no `isOutOfStock`.
   - Ante un 409 (`OUT_OF_STOCK`) el usuario ve un error genérico: `http-error.interceptor.ts` convierte cualquier
     error HTTP en `Server error code …` y descarta el código del contrato.
   - Sonar con cobertura en el front: el repo del front no tiene configuración de Sonar.
5. **009 y fila 010 `entrega-final`** (009 por replanificar con el mentor; 010: C10 hecho en el PR #14 y el resto el
   2026-12-10, sujeto a confirmación; recortable): CD con smoke test, logs JSON en
   prod, README/DEPLOYMENT.md, `SONAR_TOKEN` a un usuario técnico (issue #15, 2026-12-26), Σ
   cantidad por SKU y prefijo `__Host-`.

Orden de recorte si falta tiempo (backlog): 009 (dejar un E2E), 010 (CD manual).

## 5. Arrancar en local

Requisitos: Java 21, Docker, `psql` opcional (el script de reset usa el del contenedor si no lo hay), `jq`/`curl` para probar; `pnpm` para el front.

```bash
docker compose up -d --wait postgres
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev     # escucha en http://localhost:5271
```

- **Puerto 5432 ocupado** por un PostgreSQL nativo del sistema: no lo pares; usa otro puerto en compose y en la app
  (ambos leen `DB_PORT`):
  ```bash
  DB_PORT=55432 docker compose up -d --wait postgres
  DB_PORT=55432 ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
  ```
  Los IT no se ven afectados: Testcontainers levanta su propio PostgreSQL.
- **Permisos de Docker**: si el usuario se acaba de añadir al grupo `docker` y la sesión aún no lo tiene, ejecuta el
  comando dentro del grupo sin cerrar sesión: `sg docker -c "./mvnw verify"`.
- **Docker Engine nativo vs Docker Desktop**: en Linux son dos daemons distintos, con contexto y socket propios
  (`docker context ls`). Testcontainers usa por defecto `/var/run/docker.sock` (Engine nativo). Si solo corre Docker
  Desktop (`systemctl --user start docker-desktop`), hay que apuntar `DOCKER_HOST` a su socket o usar el Engine
  nativo; comprueba con `docker info` qué daemon responde antes de culpar a los tests.
- **Demo con la imagen Docker** (sin Java en el equipo): `docs/demo-local.md`.
- **Restaurar el stock de la demo** (tras pedidos de prueba o antes de presentar): `scripts/reset-demo-stock.sh`
  (por defecto `127.0.0.1:5432`, como `compose.yaml`; `DB_PORT=55432 scripts/reset-demo-stock.sh` si publicaste
  Postgres en otro puerto). Reaplica el `INSERT` de V4, conserva los pedidos y se niega a tocar hosts no locales;
  sin `psql` en el equipo usa el del contenedor (`docker compose exec -T postgres psql`).
- **Comprobar**: `curl -s localhost:5271/api/v1/inventory/CL-01-GR | jq` (stock 10; `CL-01-GY` → 0), Swagger UI en
  `http://localhost:5271/swagger-ui.html`, recorrido completo en `specs/004-inventario-pedidos/quickstart.md`.
- **Front** (en su repo): `NX_DAEMON=false pnpm nx run-many -t serve --projects="mfe_explore,mfe_decide,mfe_checkout"`
  y, en otra terminal, `NX_DAEMON=false pnpm nx serve shell --skipRemotes=mfe_explore,mfe_decide,mfe_checkout`
  (puertos 4200–4203). `--devRemotes` deja el shell en blanco.

Tests: `./mvnw test` (unit + arquitectura), `./mvnw verify` (+ integración; necesita Docker), `./mvnw spotless:apply`
(formato). Detalle en `TESTING.md`.

## 6. Ciclo de trabajo con Spec Kit

Una funcionalidad = una spec = una rama `NNN-nombre` = un PR.

```
/speckit-specify → /speckit-clarify → (aprobación) → /clear
/speckit-plan → /speckit-tasks → /speckit-analyze → (aprobación) → /clear
/speckit-implement   (dominio → aplicación → adaptadores; prueba primero)
/review-spec         (subagentes spec, arquitectura y seguridad) → corregir, diferir o aceptar cada hallazgo
/pr → /log-practica
```

- Cambios de principio o de arquitectura → `/adr` antes de tocar código.
- El contrato lo manda el front real: leer sus modelos y servicios antes de especificar (ADR 0008 y 0011).
- Antes de configurar Boot 4 / Jackson 3, cargar la skill `spring-boot-4-notes` y verificar nombres en los
  metadatos de la versión exacta.
- Bitácora de prácticas y aprendizajes: `docs/practicas-ia.md`.

## 7. Reglas del repo

- **Ruleset `main-protection`** sobre la rama por defecto (copia en `docs/github/ruleset-main.json`):
  - PR obligatorio con **1 aprobación de code owner**; Oscar (`oscarmoraquind`) es el único code owner
    (`.github/CODEOWNERS`).
  - **Dismiss stale reviews on push**: cualquier push tras la aprobación la anula y hay que pedirla de nuevo.
  - **Todos los hilos de revisión resueltos** antes de fusionar.
  - Checks obligatorios y rama al día con `main`: `build` (GitHub Actions) y `SonarCloud Code Analysis`.
  - Sin borrado de la rama ni force-push.
- Antes de cualquier comando de infraestructura o de GitHub que lea archivos del repo (p. ej. un `PUT` del ruleset),
  comprobar la rama con `git branch --show-current`: el archivo que se aplica es el de la rama actual.
- Conventional commits en inglés, sin `Co-Authored-By` ni firmas de herramientas; documentación en español.
- **Un comando de barra por mensaje** al trabajar con Claude Code (`/speckit-*`, `/review-spec`, `/pr`,
  `/log-practica`…): encadenar varios en un mismo mensaje mezcla sus pasos.
- Sin secretos en el repo: configuración por variables de entorno; `SONAR_TOKEN` solo como secreto de Actions
  (`TESTING.md` §Operación de `SONAR_TOKEN`), nunca de Dependabot mientras sea personal: hasta tener el token
  del usuario técnico, los PR de Dependabot no pasan el análisis y cada actualización se aplica a mano en una
  rama propia tras revisarla; gitleaks corre en CI.
