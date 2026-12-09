# 0011 — El contrato de carrito y pedidos lo manda el front

- Estado: aceptada (aprobada 2026-11-24; enmendada el mismo día en la spec 004: `storeId` se valida contra el catálogo). **La parte "sin carrito en servidor" es una desviación temporal** por decisión del mentor (review del PR #5, A01, 2026-11-26): la cierra en el backend la spec 005\* `carrito-servidor` (2026-12-08, sujeta a confirmación con el mentor), con los 4 endpoints de la guía ligados a `ts_session`, precio real de la variante y stock; el `CartService` del front queda fuera de su alcance ([decisión del mentor en la issue #7](https://github.com/JesusJs/the-tractor-store-backend-java/issues/7#issuecomment-7393819217); [issue del front](https://github.com/JesusJs/the-tractore-store/issues/1)). Registrada en `docs/requisitos.md` y `docs/backlog.md`. **Cerrada en el backend el 2026-12-04** (ver la Actualización 2026-12-04 al final); el front sigue con `localStorage` hasta su issue #1.
- Fecha: 2026-11-24
- Reemplaza: ADR 0007. Amplía: ADR 0009 (sesión en `shared`). Modifica: ADR 0002 (consumidores de `OrderPlaced`).

## Contexto
Se revisó el front Angular (`packages/shared-catalog/src/lib/cart.service.ts`, `models/catalog.models.ts` y `packages/mfe-checkout/src/page/{cart,checkout,thanks}`). El carrito **vive en `localStorage`** (clave `tractor_cart`) y el front solo llama a cuatro endpoints:

| Llamada | Para qué | Qué hace el front |
|---|---|---|
| `GET /cart` | Que el backend ponga la cookie de sesión | `responseType: 'text'`; ignora el cuerpo y cualquier error |
| `GET /inventory/{sku}` | Stock en la ficha | Lee `{ sku, stock }` |
| `POST /orders` | Confirmar pedido | Envía `{ firstName, lastName, storeId, extraPickups?, items[] }`; lee `receipt.id` |
| `GET /orders/{id}` | Página de gracias (`?orderId=` en la URL) | Pinta un `OrderReceipt` |

Hechos comprobados en el código del front:
- **Identificador de línea**: `items[].variantId` es el SKU de la variante (`addToCart(sku)` lo guarda ahí). Si el SKU ya no aparece en el catálogo, `hydrateCart` deja `variantName = ''` y `placeOrder` envía `variantId: ''`.
- Cada línea lleva además `productId`, `productName`, `variantName` (= SKU), `price`, `quantity` e `image`. **`price` es el precio "desde" del producto** (`product.price`, mínimo de variantes, ADR 0008), no el de la variante.
- **`extraPickups` no llega como array**: `placeOrder` lo convierte en un string unido con `", "` o lo omite si está vacío, aunque el tipo `OrderPayload` diga `string[]`.
- `OrderReceipt` = `{ id, firstName, lastName, storeId, extraPickups: string[], items: OrderReceiptItem[], subTotal, tax, total, placedAt, status }`; los ítems tienen la misma forma que los del payload. La página de gracias hace `o.extraPickups.length`, así que nunca puede ser `null`.
- **IVA**: el front calcula `tax = subTotal * 0.21` y `total = subTotal + tax` en `number` de JavaScript, **sin redondear**. El redondeo solo ocurre al pintar, con `Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' })`: 2 decimales, mitades hacia arriba (`halfExpand`).
- El front no lee la cookie (es HttpOnly); el comentario que la llama `tractor_session` no afecta al nombre real `ts_session`.

`docs/api-contract.md` describía en cambio un carrito en servidor (4 endpoints), un `Order` con `lineItems`/`createdAt`, dinero "sin IVA" (P7) e inventario con `inStock`; y la ADR 0007 hacía que `order` vaciara el carrito por `cart.api`. Nada de eso lo usa el front, que no cambia.

Además, para responder 409 `OUT_OF_STOCK` al confirmar, `order` tiene que consultar `inventory.api`. Si `inventory` siguiera escuchando `OrderPlaced` (publicado en `order.api`, ADR 0002) habría un ciclo `order ↔ inventory`, que `ApplicationModules.verify()` rechaza (mismo problema que resolvió la ADR 0007 con `cart`).

## Decisión
Como en la ADR 0008, **el front manda**: las secciones Inventory, Cart y Order del contrato se reescriben con la forma que consume el front y **no hay carrito en servidor** por ahora (diferido).

- **`GET /api/v1/inventory/{sku}`** → `{ sku, stock }` (sin `inStock`).
- **`GET /api/v1/cart`**: solo garantiza la cookie `ts_session` (la crea si no existe) y responde 200 con un carrito vacío con la forma `Cart` del front. `GET /cart/mini`, `POST /cart/items` y `DELETE /cart/items/{sku}` salen del contrato.
- **`POST /api/v1/orders`** → **201** + `Location: /api/v1/orders/{id}` + `OrderReceipt` en el cuerpo (el front lee `receipt.id`).
  - De cada línea usa **solo `variantId` (SKU) y `quantity`**; ignora `price`, `productId`, `productName`, `variantName` e `image` que envía el cliente y los obtiene de `catalog.api` (precio real de la variante).
  - Guarda `firstName` y `lastName` tal cual llegan del cliente. **`storeId` se valida** contra las tiendas del catálogo con un método de existencia de tienda de `catalog.api` y, si existe, se guarda tal cual; si no → 404 `STORE_NOT_FOUND` (enmienda del 2026-11-24, spec 004 FR-011: el backend no se fía del validador del formulario del front).
  - **`extraPickups` es texto libre**: se guarda tal cual; el recibo lo devuelve como lista partiendo por `", "`, y `[]` si no llegó. Nunca `null`.
  - Crea la cookie `ts_session` si no existe y liga el pedido a ella.
  - Errores: `items` vacío → 409 `CART_EMPTY`; `variantId` vacío → 400 `VALIDATION_ERROR` (`@NotBlank`); `storeId` que no es una tienda del catálogo → 404 `STORE_NOT_FOUND`; SKU con formato válido inexistente → 404 `VARIANT_NOT_FOUND`; `quantity < 1` → 400 `VALIDATION_ERROR`; stock insuficiente → 409 `OUT_OF_STOCK`.
- **`GET /api/v1/orders/{id}`** → `OrderReceipt`; pedido de otra sesión o inexistente → 404 `ORDER_NOT_FOUND`.
- **IVA del 21 %** calculado en el backend: `tax = subTotal × 0,21` redondeado a 2 decimales con `RoundingMode.HALF_UP` (equivale al `halfExpand` con que el front pinta importes positivos); `total = subTotal + tax`. Deja sin efecto el "sin IVA" (P7) del contrato.
- **Stock síncrono**: el caso de uso de confirmar pedido valida **y descuenta** el stock llamando a `inventory.api`, en la misma transacción que guarda el pedido. `inventory` sale de los listeners de `OrderPlaced`; el único consumidor es `notifications` (log "email enviado"), vía Event Publication Registry (ADR 0002).
  - **Descuento condicional y atómico en BD**: `UPDATE inventory_stock SET stock = stock - :qty WHERE sku = :sku AND stock >= :qty`. Si afecta 0 filas → 409 `OUT_OF_STOCK`. Nunca leer-y-luego-escribir: así dos pedidos simultáneos sobre el mismo SKU no pueden dejar el stock negativo.
  - **Todo o nada**: la transacción la abre el caso de uso en `application` (`@Transactional`). Si una línea de un pedido de varias falla, se revierten los descuentos ya hechos y el pedido no se guarda.
- **Tradeoff aceptado**: el inventario pasa a ser síncrono a cambio de atomicidad (sin sobreventa ni compensaciones) y de no tener ciclo entre módulos. El patrón de eventos con outbox (constitución V) queda demostrado con `notifications`.
- **Sesión en `shared`**: el componente que lee o crea la cookie `ts_session` es técnico y transversal (lo usan `cart` y `order`) y vive en `shared.infrastructure.web`. Amplía la ADR 0009.
- **Validación técnica de entrada en `shared`** (review del PR #5, A08 y A06): `JsonCoercionConfiguration` (un número, decimal o booleano JSON en un campo `String` → 400 `MALFORMED_REQUEST`; Jackson 3 no tiene propiedad para ello) e `InputPatterns` (patrón de id de catálogo compartido por `GET /inventory/{sku}` y `POST /orders`). Amplía la ADR 0009 igual que la sesión.
- **Dependencias**:
  - `order → catalog :: api, inventory :: api, shared` (ya no `cart :: api`).
  - `cart → shared` (con el carrito vacío no necesita `catalog` ni `inventory`).
  - `inventory → shared` (ya no `order :: api`).
  - `notifications → order :: api` (sin cambios).

## Alternativas consideradas
- **Carrito en servidor** (el contrato anterior): el front no lo llama; para usarlo habría que cambiar el checkout del front, y el front no cambia.
- **Carrito en servidor además del de `localStorage`**: nadie lo consumiría y no hay tiempo antes de la demo (principio VII, YAGNI).
- **Aceptar el precio que envía el front**: viola la constitución IV y el front envía el precio "desde", no el de la variante.
- **Descontar stock escuchando `OrderPlaced`**: o bien crea el ciclo `order ↔ inventory`, o bien obliga a que `order` no valide stock (sin 409 y con riesgo de stock negativo, porque el listener es asíncrono).
- **Cookie duplicada en `cart` y `order`**: dos implementaciones de una regla de seguridad (ADR 0004) que tienen que coincidir.

## Consecuencias
- Positivas:
  - El checkout del front funciona sin cambios contra el backend Java.
  - Precio, IVA y stock siguen siendo autoridad del backend.
  - Confirmar pedido es atómico: pedido guardado y stock descontado en la misma transacción, o ninguna de las dos cosas; no hay sobreventa.
  - Las dependencias quedan sin ciclos y `cart` se reduce a un endpoint.
- Negativas / deuda aceptada:
  - **Totales distintos entre carrito y recibo** cuando una variante cuesta más que el precio "desde": el carrito del front usa `product.price` (ADR 0008) y el recibo el precio real. Ejemplo: `AU-07-YE` aparece a 4000 en el carrito y a 5000 en el recibo (IVA y total cambian en proporción). Se acepta temporalmente. La spec 005\* `carrito-servidor` (2026-12-08, sujeta a confirmación con el mentor) añade el carrito en servidor con el precio real, pero el `CartService` del front queda fuera de su alcance (decisión del mentor en la issue #7), así que la diferencia sigue en la demo hasta la issue #1 del front (ver Estado).
  - El carrito no sobrevive a otro navegador ni se valida en servidor hasta que se confirma el pedido.
  - `order` queda acoplado de forma síncrona a `inventory.api` (descontar, con `decreaseStock`: el `UPDATE` condicional consulta y descuenta en un solo paso); si el descuento falla, se deshace el pedido. Separar inventario en otro servicio obligaría a rehacer esto con eventos y compensaciones.
  - `inventory` deja de ser ejemplo de consumidor de eventos; solo queda `notifications`.
  - El backend acepta en el body campos que ignora (`price`, `productName`, …).
  - `extraPickups` es texto sin validar contra tiendas; un nombre con `", "` dentro se partirá en dos en el recibo.
  - `catalog.api` e `inventory.api` necesitan operaciones públicas nuevas (variante por SKU con precio, nombre e imagen; existencia de tienda por id; descontar stock con `decreaseStock`).
- Cómo se verifica:
  - `ModularityTests`: `allowedDependencies` según la lista de arriba; un listener de `OrderPlaced` en `inventory` rompe el build.
  - Test unitario de dominio del IVA con casos de redondeo (p. ej. subtotal 0,05 → tax 0,01).
  - Test de regresión "precio enviado por el cliente": un `price` manipulado en el body no cambia el `subTotal` (constitución IV).
  - `@WebMvcTest` con el body exacto que envía `cart.service.ts` (`extraPickups` como string) y con la forma JSON de `OrderReceipt` (`extraPickups: []` cuando falta).
  - Test de integración (Testcontainers): `POST /orders` sin cookie la crea; `GET /orders/{id}` con otra cookie → 404; sin stock → 409 y ni pedido ni descuento.
  - Test de `POST /orders` con un `storeId` inexistente: 404 `STORE_NOT_FOUND`, sin pedido ni descuentos.
  - Test de integración de pedido con varias líneas donde la última no tiene stock: 409, ningún descuento aplicado y ningún pedido guardado.
  - Test de concurrencia (Testcontainers): dos pedidos simultáneos por el último ejemplar del mismo SKU → uno 201 y otro 409; el stock queda en 0, nunca negativo.
  - Validación manual con el front real: ficha → carrito → checkout → página de gracias.

## Aplicado tras aceptarse
- Enmienda MINOR **1.3.0** de la constitución (aprobada 2026-11-24; ampliada en la review del PR #5 con la fecha de la demo, A02, y la validación técnica de entrada en `shared`, A08):
  - **II**: `shared` admite también la sesión por cookie.
  - **IV**: "el cliente nunca envía precios" → "el backend ignora cualquier precio que envíe el cliente".
  - **V**: la razón ya no incluye desacoplar `inventory` (solo `notifications`).
  - **VI**: la cookie liga los pedidos; el carrito no está en servidor.

## Actualización 2026-12-04 (spec 005\* `carrito-servidor`)
Cierra **en el backend** la desviación temporal del Estado (FR-026 de la spec 005\*). Aprobada por el autor el 2026-12-04 junto con la enmienda MINOR **1.5.0** de la constitución.

- **Contrato**: vuelven las 4 rutas de la guía, todas con la cookie `ts_session` (detalle en `docs/api-contract.md` y `specs/005-carrito-servidor/contracts/cart-api.md`):
  - `GET /api/v1/cart` → `Cart` de la sesión (ya no siempre vacío), con el precio real de la variante leído del catálogo al pintar y totales con IVA 21 % `HALF_UP`.
  - `GET /api/v1/cart/mini` → `{ totalItems }` (D5), el mismo valor que `GET /cart`.
  - `POST /api/v1/cart/items` con `{ sku }` → suma una unidad y responde 200 con el `Cart` completo (D8). Errores, en este orden: 400 `MALFORMED_REQUEST`/`VALIDATION_ERROR`, 404 `VARIANT_NOT_FOUND`, 400 `VALIDATION_ERROR` por límites (50 líneas, 99 unidades; D9), 409 `OUT_OF_STOCK` (`cantidad + 1 > stock`, sin reserva; D6).
  - `DELETE /api/v1/cart/items/{sku}` → 200 con el `Cart` sin esa línea; idempotente si no está (D7). Cierra la regresión .NET "quitar un SKU vaciaba el carrito".
  - Ningún código de error nuevo. Los 400 de validación o de cuerpo ilegible no fijan la cookie, como en `POST /orders` (research R10).
- **Dependencias**: `cart → catalog :: api, inventory :: api, shared` (antes `cart → shared`). Sin ciclos: ni `catalog` ni `inventory` dependen de `cart`, `order` no depende de `cart` y `cart` no escucha `OrderPlaced`.
- **`inventory.api`** gana `int availableUnits(String sku)`, **de solo lectura** (0 si no hay fila de stock; D3). `decreaseStock` no cambia.
- **Jerarquía de errores de `shared`**: `ErrorKind.INVALID` + `InvalidRequestException` (abstracta, Java puro), traducida a 400 con el `code` de la excepción. La usan los límites del carrito, que solo el dominio puede comprobar (research R7). Amplía lo que ya admite el principio II.
- **Reloj único en `shared`**: el bean `Clock` (`Clock.systemUTC()`) pasa de `order.infrastructure.config.OrderClockConfiguration` (se borra) a `shared.infrastructure.config.ClockConfiguration`, para que `order` y `cart` usen el mismo sin `@Qualifier` (research R9). Entra en la lista cerrada de `shared` del principio II con la 1.5.0.
- **`POST /orders` no cambia** (D1): sigue usando las líneas del cuerpo y no lee el carrito del servidor.
- **Deuda (D4)**: vaciar el carrito del servidor al confirmar queda fuera de alcance: `OrderPlaced` no lleva la sesión y el front no usa el carrito del servidor. Ligada al `CartService` del front ([issue del front #1](https://github.com/JesusJs/the-tractore-store/issues/1)); fila 010 de `docs/backlog.md`. La purga de carritos abandonados también va a la fila 010 (D10).
- **Lo que sigue abierto**: el front mantiene el carrito en `localStorage` con el precio "desde" (`AU-07-YE`: 4000 en el carrito del front, 5000 en el recibo) hasta su issue #1.
- **Constitución 1.5.0**: principio VI ("carrito en servidor en el backend, ligado a `ts_session`; el front sigue con `localStorage` hasta su issue #1") y principio II (`ClockConfiguration` en `shared`).
- Cómo se verifica: `ModularityTests` con las nuevas `allowedDependencies` de `cart`; `CartTest` y `CartApiIT` con la regresión .NET; `CartConcurrencyIT` (dos añadidos simultáneos → cantidad 2); los IT de pedidos pasan sin modificarse tras el traslado del reloj (`OrderPlacedEventIT`).
