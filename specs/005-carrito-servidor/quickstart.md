# Quickstart: validar 005\* carrito en servidor

Guía para comprobar de punta a punta que la funcionalidad cumple la spec. Las formas exactas están
en [contracts/cart-api.md](contracts/cart-api.md), y las tablas en [data-model.md](data-model.md).
Las secciones siguen las prioridades: §3 = P1, §4–§5 = P2, §6 = P3, §7 = compatibilidad con el
front.

## Prerrequisitos

- Java 21, Docker en marcha, `jq` y `curl`.
- Rama `005-carrito-servidor`.
- Si el puerto 5432 está ocupado por un PostgreSQL nativo, usa `DB_PORT=55432` en los comandos de
  compose y de la app.
- Para §7, el repo del front con dependencias instaladas: primero se arrancan los remotes y después
  el shell con `--skipRemotes` (Nx).

## 1. Pirámide de tests

```bash
./mvnw test
```

Esperado: verde. Incluye `CartTest` (suma, límites 50/99, stock, quitar, orden; regresión .NET),
`CartAmountsTest` (parametrizado, subtotal 0,05 → IVA 0,01), los `*ServiceTest` del carrito,
`GetStockServiceTest` e `InventoryApiAdapterTest` con `availableUnits`, `GlobalExceptionHandlerTest`
(`INVALID` → 400), `CartControllerTest` (4 rutas, validación, cookie), `ModularityTests` (sin
ciclos con `cart → catalog :: api, inventory :: api`) y `HexagonalArchitectureTests`.

```bash
./mvnw verify
```

Esperado: verde. Añade `CartPersistenceIT`, `CartApiIT` (flujo con cookie), `CartConcurrencyIT`
(SC-005) y **los IT de pedidos sin modificar** (`OrderApiIT`, `OrderConcurrencyIT`,
`OrderPlacedEventIT`…; FR-019, SC-008). La cobertura de JaCoCo se mantiene ≥ 80 %.

## 2. Arrancar

```bash
docker compose up -d --wait postgres
```

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Esperado: Flyway aplica `V7__cart_schema.sql` y la app arranca en `http://localhost:5271`.

```bash
docker compose exec postgres psql -U tractor -d tractor -c '\d cart_line'
```

Esperado: PK `(session_id, sku)`, `CHECK (quantity >= 1 AND quantity <= 99)` (así lo muestra `psql`; equivale al `BETWEEN` de la migración) y FK solo a `cart_cart`
(usuario y BD por defecto de `compose.yaml`; ajústalos si defines `DB_USER`/`DB_NAME`).

## 3. P1: ver el carrito

```bash
curl -si -c /tmp/ts.jar http://localhost:5271/api/v1/cart
```

Esperado: `200`, `Set-Cookie: ts_session=…; Path=/; HttpOnly; SameSite=Lax` y el cuerpo
`{"items":[],"totalItems":0,"subTotal":0.00,"tax":0.00,"total":0.00}` (importes con dos decimales).

```bash
curl -si -b 'ts_session=no-es-un-uuid' http://localhost:5271/api/v1/cart
```

Esperado: `200`, carrito vacío y una cookie **nueva** (FR-002).

## 4. P2: añadir

```bash
curl -s -b /tmp/ts.jar -H 'Content-Type: application/json' -d '{"sku":"CL-01-GR"}' http://localhost:5271/api/v1/cart/items | jq
```

```bash
curl -s -b /tmp/ts.jar -H 'Content-Type: application/json' -d '{"sku":"CL-01-GR"}' http://localhost:5271/api/v1/cart/items | jq
```

```bash
curl -s -b /tmp/ts.jar -H 'Content-Type: application/json' -d '{"sku":"AU-07-YE","price":1}' http://localhost:5271/api/v1/cart/items | jq
```

Esperado tras los tres: `items` = `CL-01-GR` × 2 y después `AU-07-YE` × 1 con `price` **5000.00**
(no 4000, y el `price` enviado se ignora), `totalItems` 3, y `subTotal`, `tax` y `total` iguales a
los calculados a mano con el precio del catálogo.

Errores (cada uno deja el carrito igual; compruébalo con `GET /cart` después):

| Petición (`-d`) | Esperado |
|---|---|
| `{"sku":"XX-99-ZZ"}` | 404 `VARIANT_NOT_FOUND` |
| `{"sku":"cl-01-gr"}` | 404 `VARIANT_NOT_FOUND` (comparación exacta) |
| `{"sku":"CL-01-GY"}` | 409 `OUT_OF_STOCK` (stock 0 en `V4`) |
| `{"sku":"AU-08-WH"}` dos veces | 1.ª 200 (queda en el carrito: `totalItems` 4); 2.ª 409 `OUT_OF_STOCK` (stock 1) |
| `{"sku":""}` / `{"sku":"<script>"}` / 21 caracteres | 400 `VALIDATION_ERROR` sin el valor en la respuesta |
| `{"sku":123}` / `{"sku":true}` / `{` | 400 `MALFORMED_REQUEST` |

Los límites de 50 líneas y 99 unidades no se pueden probar con el dataset (stock 10 y 46 SKUs). Los
cubren `CartTest` y `CartApiIT`, este último sembrando `cart_line` y `inventory_stock` por SQL.

## 5. P2: quitar (regresión .NET)

```bash
curl -s -b /tmp/ts.jar -X DELETE http://localhost:5271/api/v1/cart/items/CL-01-GR | jq
```

Esperado: `200` y quedan `AU-07-YE` × 1 y `AU-08-WH` × 1 (esta última la dejó la tabla de errores de §4). **El resto del carrito no se vacía.**

```bash
curl -s -o /dev/null -w '%{http_code}\n' -b /tmp/ts.jar -X DELETE http://localhost:5271/api/v1/cart/items/CL-02-BL
```

Esperado: `200` (no está en el carrito: idempotente, D7).

```bash
curl -s -b /tmp/ts.jar -X DELETE 'http://localhost:5271/api/v1/cart/items/ABCDEFGHIJKLMNOPQRSTU' | jq .code
```

Esperado: `"VALIDATION_ERROR"`.

## 6. P3: mini-cart y documentación

```bash
curl -s -b /tmp/ts.jar http://localhost:5271/api/v1/cart/mini
```

Esperado: `{"totalItems":2}`, igual que `totalItems` de `GET /cart`. Sin cookie: `{"totalItems":0}`
y `Set-Cookie`.

Abre `http://localhost:5271/swagger-ui.html`. Esperado: la etiqueta *Cart* con las cuatro rutas,
su descripción, respuestas y errores (FR-025).

## 7. Compatibilidad con el front (SC-001, FR-019)

Con el backend de §2 en marcha, arranca el front (remotes y después el shell con `--skipRemotes`) y
recorre ficha → carrito → checkout → gracias.

Esperado:
- Sin errores de red ni de consola.
- `ts_session` aparece tras abrir el carrito (DevTools → Application → Cookies).
- El pedido se crea con las líneas de `localStorage`, y el carrito del servidor **no** se vacía
  (D1, D4): `GET /cart` con esa cookie sigue mostrando lo que se hubiera añadido por la API.
- Limitación conocida que no se arregla aquí: el carrito del front sigue mostrando el precio "desde"
  (`AU-07-YE` a 4000) hasta la issue del front #1.

## 8. Rendimiento (SC-007)

```bash
curl -s -o /dev/null -w '%{time_total}\n' -b /tmp/ts.jar http://localhost:5271/api/v1/cart
```

Esperado: < 1 s en cada una de las cuatro rutas.
