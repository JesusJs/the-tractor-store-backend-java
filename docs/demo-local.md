# Demo local con Docker (spec 006\*)

El backend y PostgreSQL arrancan con un solo comando, sin Java ni Maven en el equipo. El front Angular
(sin cambios) se arranca aparte en `http://localhost:4200` y llama a la API en `http://localhost:5271`.
La validación paso a paso está en [`specs/006-despliegue-local/quickstart.md`](../specs/006-despliegue-local/quickstart.md);
las decisiones y medidas, en su [`research.md`](../specs/006-despliegue-local/research.md).

## Requisitos

- Docker con BuildKit y Compose v2 (`docker compose version`).
- `curl` y `jq` para el smoke test.
- Para el front: Node y `pnpm` en su repositorio (ver [`docs/contexto-sesion.md`](contexto-sesion.md) §5).

## Arrancar

```bash
docker compose --profile demo up -d --build
```

Construye la imagen, arranca `postgres` y, cuando está sano, `app` con el perfil `prod`.
`docker compose --profile demo ps` debe mostrar `app` `(healthy)`.

- **Puerto 5432 ocupado** por un PostgreSQL nativo: usa otro puerto para el `postgres` de compose
  (la app lo alcanza por la red interna, así que no le afecta):

  ```bash
  DB_PORT=55432 docker compose --profile demo up -d --build
  ```

  Usa el mismo `DB_PORT` en los demás comandos de compose y en `scripts/reset-demo-stock.sh`.
- **Origen del front distinto** de `http://localhost:4200`: `CORS_ALLOWED_ORIGINS=<origen>` en el
  entorno o en `.env` (ver `.env.example`).
- **Flujo `dev`**: `docker compose up -d postgres` (sin `--profile demo`) sigue arrancando solo
  PostgreSQL.

## Comprobar

```bash
scripts/smoke-test.sh
```

Recorre *readiness*, catálogo, stock de `CL-01-GR`, sesión (cookie `ts_session` con `Secure`), un
pedido real y su recibo con la misma sesión. Sale con 0 e imprime `OK`; ante el primer fallo imprime
`FAILED: <paso> (<motivo>)` y sale con 1. Por defecto apunta a `http://localhost:5271`; otra
instancia con el perfil `prod`, con `BASE_URL=http://host:puerto scripts/smoke-test.sh` (con `dev` falla en
`session`, porque la cookie no lleva `Secure`).

Cada ejecución crea un pedido y descuenta una unidad de `CL-01-GR`.

## Restaurar el stock

```bash
DB_PORT=55432 scripts/reset-demo-stock.sh
```

Reaplica el stock sembrado por la migración V4 y conserva los pedidos. Sin `DB_PORT` usa el 5432.
Hazlo antes de presentar o cuando el smoke test falle en `stock` u `order` por `OUT_OF_STOCK`.

## Parar

```bash
docker compose --profile demo stop
```

Para los contenedores y conserva todo. `docker compose --profile demo down` además los borra, pero
**conserva el volumen** de la base de datos. **Nunca `down -v`**: borra el volumen con los datos.

La app se apaga de forma ordenada: el apagado *graceful* del servidor web viene activo por defecto
desde Boot 3.4 ([documentación de Boot 4.1](https://docs.spring.io/spring-boot/4.1/reference/web/graceful-shutdown.html)),
cada fase de apagado espera hasta 10 s (`spring.lifecycle.timeout-per-shutdown-phase`) y el ejecutor
de tareas espera hasta 10 s a que termine el listener asíncrono de notificaciones
(`spring.task.execution.shutdown.await-termination-period`). Compose da 30 s (`stop_grace_period`)
antes de matar el proceso.

## Puertos y red

- `app` se publica solo en *loopback*: `127.0.0.1:5271` y `[::1]:5271` → `8080` del contenedor. El
  8080 del anfitrión no se usa. Las dos direcciones hacen que `localhost` llegue a la app tanto si
  resuelve primero a IPv4 como a IPv6.
- **Anfitrión sin IPv6 en *loopback*** (p. ej. `ipv6.disable=1`): Docker no puede enlazar `[::1]` y
  `app` no arranca con un error de *bind*. Remedio sin tocar ficheros versionados: un
  `compose.override.yaml` local (no se sube al repositorio) que sustituya la lista de puertos:

  ```yaml
  services:
    app:
      ports: !override
        - "127.0.0.1:5271:8080"
  ```

- `postgres` se publica en `127.0.0.1:${DB_PORT:-5432}`, como en el flujo `dev`.
- El perfil `prod` usa `server.forward-headers-strategy: framework`, que confía en las cabeceras
  `X-Forwarded-*`. Sin un proxy delante, un cliente podría falsearlas; es aceptable **solo** porque
  la app se publica en *loopback* (FR-009, research R10). Con un *ingress* delante (spec 007\*), el
  contenedor debe ser alcanzable solo por él.

## Cookie `Secure` sobre `http://localhost`

La demo usa la cookie de `prod` sin cambios (`ts_session` con `Secure; HttpOnly; SameSite=Lax`).
Los navegadores tratan `http://localhost` como contexto seguro y la aceptan; front (`localhost:4200`)
y API (`localhost:5271`) son el mismo *site*, así que `SameSite=Lax` no la bloquea. Verificado con un
navegador Chromium (T013 y T031): un pedido desde el front llega a la página de gracias con su
recibo, sin *override* en compose.

## Medidas

| Qué | Valor | Dónde |
|---|---|---|
| Imagen `tractor-store-backend:local` | 246 MB de `DISK USAGE` (104 MB de `CONTENT SIZE`) | `docker image ls`, T007 y T031 |
| Suma de capas | 141,6 MB (141 582 336 bytes); límite del paso Image: 300 MB | `docker history`, T007 y T031 |
| Arranque con la imagen construida | `app` `(healthy)` en ~25 s desde `up` | T031 |
| Smoke test | 0,5–0,8 s | T024 y T031 |
| `unhealthy` tras parar `postgres` | ~40–50 s (3 reintentos × (10 s + hasta 7 s de *timeout*)); medido: 46 s y 38 s | T012 y T031 |
| `healthy` de nuevo al arrancar `postgres` | ~9 s | T012 y T031 |
| Apagado ordenado (`stop` tras un pedido) | < 1 s, con `Graceful shutdown complete` y `No publications outstanding!` | T012 y T031 |
| Paso Image de la CI | **1 min 07 s** en frío (21:00:33 → 21:01:40 UTC). Job `build` **3 min 56 s** frente a 2 min 28 s del último run de `main` ([run 47377020360](https://github.com/JesusJs/the-tractor-store-backend-java/actions/runs/47377020360)): **+1 min 28 s**. Por debajo de ~3 min → sin caché de Maven (research R9) | CI, [run 47423824081](https://github.com/JesusJs/the-tractor-store-backend-java/actions/runs/47423824081) del PR #17, 2026-12-04 |

## Desviaciones encontradas al recorrer el quickstart (T031)

- §2: el `find` de la imagen también listaba `/sys/devices/system/cpu/*/hotplug/target`, ficheros
  del kernel que no vienen del repositorio. El comando del quickstart excluye ahora `/sys` además de
  `/proc`; con esa exclusión la salida es vacía.
