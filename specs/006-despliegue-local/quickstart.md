# Quickstart: validar la demo local (006\*)

Guía de validación de punta a punta. Comandos, puertos y variables en
[contracts/demo-runtime.md](contracts/demo-runtime.md); decisiones y medidas en
[research.md](research.md).

## 0. Requisitos

- Docker con BuildKit y Compose v2 (`docker compose version`). **Ni Java ni Maven** en el anfitrión
  para §1–§6.
- `curl` y `jq` (smoke test). Java 21 solo para §7 (`./mvnw verify`).
- Si el 5432 del anfitrión está ocupado: `export DB_PORT=55432` (también lo respeta la demo).

## 1. Construir la imagen y medirla (P1, SC-003)

```bash
docker build -t tractor-store-backend:local .
```

```bash
docker image ls tractor-store-backend:local
```

Esperado: `DISK USAGE` (o `SIZE`) **< 300 MB**. Referencia del prototipo: 246 MB. Anota el valor
real en `docs/demo-local.md`.

```bash
docker history --human=false --format '{{.Size}}' tractor-store-backend:local | awk '{s+=$1} END {print s/1e6 " MB"}'
```

Esperado: < 300 MB. Es la misma comprobación que el paso Image del CI (prototipo: 141,5 MB).

## 2. Contexto sin secretos (FR-005)

Con un `.env` y un `target/` presentes en el repositorio:

```bash
docker run --rm --entrypoint sh tractor-store-backend:local -c 'find / -name ".env*" -o -name "*.git" -o -name target 2>/dev/null | grep -v -e ^/proc -e ^/sys'
```

Esperado: salida vacía (`/proc` y `/sys` son del kernel, no de la imagen).

## 3. Arrancar la demo (P2, SC-001)

```bash
docker compose --profile demo up -d --build
```

```bash
docker compose --profile demo ps
```

Esperado: `app` `(healthy)` en ~15 s, publicado solo en `127.0.0.1:5271->8080/tcp` y
`[::1]:5271->8080/tcp`; `postgres` `(healthy)`.

```bash
curl -sv -o /dev/null http://localhost:5271/actuator/health/readiness 2>&1 | grep -E 'Established|HTTP/1.1'
```

Esperado: conexión establecida por `::1` (si `localhost` resuelve primero a IPv6) y `200`.

```bash
docker compose exec app id -u
```

Esperado: `10001`.

```bash
docker compose exec app cat /proc/1/cmdline
```

Esperado: empieza por `java` (no `sh`).

## 4. Smoke test (P4, SC-001, SC-002)

```bash
time scripts/smoke-test.sh
```

Esperado: seis pasos `OK`, salida 0, < 10 s. Comprueba también `Secure` en `ts_session`.

```bash
BASE_URL=http://127.0.0.1:5999 scripts/smoke-test.sh
```

Esperado: salida ≠ 0 con `FAILED: readiness …`.

Si falla en `stock` u `order` por `OUT_OF_STOCK`: `scripts/reset-demo-stock.sh` (con el mismo
`DB_PORT`).

## 5. Pedido desde el front sin cambios (AS2.4, SC-005)

1. Arranca el front (ver la memoria del proyecto *Arranque local del front*) en
   `http://localhost:4200`.
2. Compra un producto con stock y confirma el pedido.

Esperado: página de gracias con el recibo (sin 404). En DevTools → Application → Cookies,
`ts_session` aparece con `Secure` y `SameSite=Lax`.

Comprueba además en DevTools → Network que las llamadas a `localhost:5271` responden (la app
escucha en `127.0.0.1` y en `::1`).

- Si falla la cookie: aplicar el *override* de R10 en compose **citando el fallo** (FR-011).

## 6. Salud y apagado (AS1.3, AS2.5, FR-013/014)

Con la demo en marcha:

```bash
docker compose stop postgres
```

Esperado: tras ~40–50 s, `docker compose --profile demo ps` muestra `app` `(unhealthy)`
(3 reintentos × (10 s de intervalo + hasta 7 s de *timeout* del `HEALTHCHECK`); medido en
T012: 46 s). Al arrancar
de nuevo `postgres` (`docker compose start postgres`), `app` vuelve a `(healthy)`.

Para el apagado ordenado, confirma un pedido (§4 o §5) e inmediatamente:

```bash
docker compose --profile demo stop
```

```bash
docker compose --profile demo logs app | grep -E 'Graceful shutdown|publications outstanding'
```

Esperado: `Commencing graceful shutdown` → `Graceful shutdown complete` → `No publications
outstanding!`. Sale antes de los 30 s del `stop_grace_period`.

## 7. Tests automáticos (P3, P4, SC-004)

```bash
./mvnw verify
```

Esperado: verde, incluidos `ProdProfileWithoutDbUrlIT` (la causa nombra `DB_URL`),
`SecurityHeadersFilterTest`, `RequestBodyLimitFilterTest` y `RequestLimitsIT` (`nosniff`; 65 536
pasa; 65 537 con `Content-Length` y *chunked* → 413 `PAYLOAD_TOO_LARGE` con `X-Trace-Id` =
`traceId`; `GET` con 100 KB → 413; `Origin` no permitido + 100 KB → 413).

Comprobación manual del 413 *chunked* contra la demo:

```bash
head -c 70000 /dev/zero | tr '\0' a | curl -s -i -H 'Transfer-Encoding: chunked' -H 'Content-Type: application/json' --data-binary @- http://localhost:5271/api/v1/orders
```

Esperado: `HTTP/1.1 413`, `X-Content-Type-Options: nosniff` y el cuerpo
`{"code":"PAYLOAD_TOO_LARGE",…}`.

## 8. Flujo `dev` intacto (AS2.2, SC-008)

```bash
docker compose --profile demo down
```

```bash
docker compose up -d postgres
```

```bash
docker compose ps --services --status running
```

Esperado: solo `postgres`.
