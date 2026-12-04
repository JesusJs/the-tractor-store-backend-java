# Contrato de ejecución de la demo local

Interfaz que la demo ofrece al evaluador y al equipo: comandos, puertos, variables y el smoke test.
No toca la API HTTP (ver `docs/api-contract.md`).

## Comandos

| Acción | Comando | Resultado esperado |
|---|---|---|
| Arrancar | `docker compose --profile demo up -d --build` | `postgres` y `app` en marcha; `app` `healthy` |
| Estado | `docker compose --profile demo ps` | `app` `Up … (healthy)`, puertos `127.0.0.1:5271->8080/tcp` y `[::1]:5271->8080/tcp` |
| Comprobar | `scripts/smoke-test.sh` | sale 0 en < 10 s |
| Restaurar stock | `DB_PORT=<puerto> scripts/reset-demo-stock.sh` | stock de `V4` (mismo `postgres` y volumen que `dev`) |
| Parar | `docker compose --profile demo stop` | apagado ordenado (log `Graceful shutdown complete`) |
| Flujo `dev` (sin cambios) | `docker compose up -d postgres` | solo `postgres` |

## Puertos del anfitrión

| Servicio | Publicación | Notas |
|---|---|---|
| `app` | `127.0.0.1:5271` y `[::1]:5271` → contenedor `8080` | solo *loopback*; el puerto que el front tiene fijo (`tokens.ts`); `localhost` llega aunque resuelva a `::1`; el 8080 del anfitrión no se usa. Sin IPv6 en *loopback* el contenedor no arranca (ver `docs/demo-local.md`) |
| `postgres` | `127.0.0.1:${DB_PORT:-5432}` | sin cambios; `app` usa la red interna (`postgres:5432`), no este puerto |

## Variables del servicio `app`

Todas con valor por defecto público de desarrollo, de modo que la demo funciona sin `.env`. Un
`.env` local (ignorado por git) puede sobrescribirlas.

| Variable | Valor por defecto en compose | Origen |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` (fijo) | FR-008 |
| `DB_URL` | `jdbc:postgresql://postgres:5432/${DB_NAME:-tractor}` | red interna de compose |
| `DB_USER` | `${DB_USER:-tractor}` | `.env.example` |
| `DB_PASSWORD` | `${DB_PASSWORD:-tractor}` | `.env.example` (público, no secreto) |
| `CORS_ALLOWED_ORIGINS` | `${CORS_ALLOWED_ORIGINS:-http://localhost:4200}` | FR-010 |
| `TRACTORSTORE_SESSION_SECURECOOKIE` | **no se define** (manda `prod`: `true`) | FR-011; solo se añade si falla, citando el fallo |

`.env.example` añade, comentada, `CORS_ALLOWED_ORIGINS=http://localhost:4200` para documentarla.

## `scripts/smoke-test.sh`

| Entrada | Valor |
|---|---|
| `BASE_URL` | por defecto `http://localhost:5271` |
| Requisitos del anfitrión | `bash`, `curl`, `jq` |

| # | Paso (nombre impreso) | Petición | Comprobación |
|---|---|---|---|
| 1 | `readiness` | `GET /actuator/health/readiness` | 200 y `.status == "UP"` |
| 2 | `catalog` | `GET /api/v1/catalog/stores` | 200, al menos una tienda; toma su `id` |
| 3 | `stock` | `GET /api/v1/inventory/CL-01-GR` | 200 y `.stock > 0` (si no, indica `reset-demo-stock.sh`) |
| 4 | `session` | `GET /api/v1/cart` | 200; `Set-Cookie: ts_session=<uuid>` con atributo `Secure` |
| 5 | `order` | `POST /api/v1/orders` con `Cookie: ts_session=<uuid>` y el `OrderPayload` de `specs/004-inventario-pedidos/contracts/orders-api.md` | 201 y `Location`; si 409 `OUT_OF_STOCK` → mensaje con `reset-demo-stock.sh` |
| 6 | `receipt` | `GET /api/v1/orders/{id}` con la misma cookie | 200 y el mismo `id` (misma sesión) |

Salida: 0 si todos pasan; ≠ 0 en el primer fallo con `FAILED: <paso> (<motivo>)` en *stderr*.
La cookie va como cabecera explícita (no con el *jar* de `curl`).
