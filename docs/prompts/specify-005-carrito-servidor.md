Funcionalidad: **carrito en servidor** (spec 005\* `carrito-servidor`, issue #7). Cierra **en el
backend** la desviación temporal de la ADR 0011 ("sin carrito en servidor"). Decisión del mentor en
la [issue #7](https://github.com/JesusJs/the-tractor-store-backend-java/issues/7#issuecomment-7393819217):
**solo backend**; el `CartService` del front queda fuera de alcance
([issue del front #1](https://github.com/JesusJs/the-tractore-store/issues/1)).

> **Directorio de la spec**: Spec Kit numera por el siguiente libre y crearía `specs/007-…`.
> Usa **`SPECIFY_FEATURE_DIRECTORY=specs/005-carrito-servidor`** tal cual. La rama
> `005-carrito-servidor` ya existe (apilada sobre `006-despliegue-local`): no crees otra rama.

Qué y por qué:
- Como visitante anónimo quiero añadir variantes a mi carrito, quitar una y ver el carrito y el
  mini-cart con el **precio real de cada variante** y el stock comprobado, ligado a mi cookie de
  sesión y sin registrarme.
- Como frontend (ya implementado, **no cambia**) necesito que `GET /api/v1/cart` siga fijando la
  cookie `ts_session`, y que `POST /api/v1/orders` siga aceptando las líneas que envío desde
  `localStorage`.
- Como equipo queremos cumplir la tabla *Módulo Cart* de la guía (sesión 2) con precio y stock como
  autoridad del backend, y cerrar la regresión .NET "quitar un SKU vaciaba el carrito".

Fuente de verdad (en este orden; léelas antes de escribir la spec):
1. `.specify/memory/constitution.md` (1.4.1), en especial II, IV y **VI** ("el carrito no está en
   servidor": esta spec lo enmienda; ver "Documentación que cambia").
2. `docs/adr/0011-contrato-carrito-y-pedidos-segun-front.md` (Estado, Decisión, Dependencias,
   Consecuencias) y `docs/adr/0004-api-v1-y-sesion-por-cookie.md`.
3. `docs/api-contract.md`: Convenciones, Error único, Cart, Order y Modelos (`Cart`, `CartItem`).
4. `docs/requisitos.md` (funcional 4 y 6, fila *Módulo Cart* de la tabla de desviaciones) y la fila
   005\* de `docs/backlog.md`.
5. Guía, sesión 2, tabla *Módulo Cart*: `GET /api/cart` (carrito completo: line items, total, SKUs),
   `GET /api/cart/mini` (resumen para el MiniCart del header, "solo quantity"),
   `POST /api/cart/items` (body `{ sku }`), `DELETE /api/cart/items/{sku}`. El mentor escribió
   `/api/cart` como abreviatura: las rutas van bajo **`/api/v1`** (ADR 0004).
6. El front, **solo lectura** (si hace falta, `/add-dir` del repo del front):
   `packages/shared-catalog/src/lib/cart.service.ts`, `packages/shared-catalog/src/models/catalog.models.ts`
   y `packages/ts-design-system/src/lib/mini-cart/mini-cart.component.ts`.
   No inventes campos: si algo no cuadra, márcalo `[NEEDS CLARIFICATION]`.

Hallazgos del front (verificados, no los cambies):
- `loadCart()` llama `GET /cart` con `withCredentials: true` y `responseType: 'text'`, **ignora el
  cuerpo y los errores** y lee el carrito de `localStorage` (`tractor_cart`). Cualquier cuerpo JSON
  válido con 200 sigue siendo compatible; lo que no puede cambiar es que fije `ts_session`.
- `addToCart(sku)` y `removeFromCart(sku)` son locales y devuelven `Observable<Cart>`; el front no
  llama a `/cart/mini`, `POST /cart/items` ni `DELETE /cart/items/{sku}`.
- `removeFromCart` filtra solo ese SKU (el comportamiento esperado para la regresión .NET).
- `Cart { items: CartItem[]; totalItems; subTotal; tax; total }` y
  `CartItem { productId; variantId /* SKU */; productName; variantName; price; quantity; image }`.
- `placeOrder()` envía las líneas de `localStorage`: **por eso `POST /orders` no cambia**.

## Decisiones ya tomadas (aprobadas por mí el 2026-12-04; no abrir como `[NEEDS CLARIFICATION]`)
| # | Decisión |
|---|---|
| D1 | `POST /orders` **no cambia**: sigue recibiendo las líneas del front, no lee el carrito del servidor ni lo vacía. La fila 005\* de `docs/backlog.md` (hoy dice "parte del carrito del servidor y lo vacía") se corrige. |
| D2 | Enmienda **MINOR de la constitución a 1.5.0** (aprobada): VI pasa a "carrito en servidor en el backend, ligado a `ts_session`; el front sigue con `localStorage` hasta su issue #1". Se registra con una sección **"Actualización 2026-12-04"** en la ADR 0011: desviación cerrada en el backend, pendiente en el front ([issue del front #1](https://github.com/JesusJs/the-tractore-store/issues/1)). |
| D3 | `InventoryApi` gana una operación pública **de solo lectura** del stock por SKU; `decreaseStock` no cambia. |
| D4 | **Vaciar el carrito al confirmar queda fuera de alcance**: `OrderPlaced` no lleva `sessionId` (minimización, review 004 C5) y el front no usa el carrito del servidor. Se registra como deuda para cuando exista el `CartService` del front (fila en `docs/backlog.md` y Consecuencias de la ADR 0011; requisito funcional 6 anotado como pendiente). `cart` no escucha `OrderPlaced` y `order` no depende de `cart`. |
| D5 | `GET /api/v1/cart/mini` → `{ "totalItems": number }`. |
| D6 | Stock al añadir: se exige `cantidad en carrito + 1 ≤ stock`; si no, 409 `OUT_OF_STOCK` y el carrito no cambia. No se reserva stock: la validación definitiva sigue en `POST /orders`. |
| D7 | `DELETE` de un SKU que no está en el carrito → **200 idempotente** con el carrito actual. |
| D8 | `POST /cart/items` y `DELETE /cart/items/{sku}` → **200 con el `Cart` completo**. |
| D9 | Límites: **máx. 50 líneas** por carrito y **99 unidades** por línea; superarlos → **400**. |
| D10 | Purga de carritos abandonados **diferida a la fila 010** con fecha **2026-12-15**. |

## Historias priorizadas

### P1 — Ver el carrito de mi sesión (MVP; compatible con el front actual)
- `GET /api/v1/cart` → 200 `Cart` con la forma del contrato, ahora con las líneas guardadas para
  la sesión (vacío si no hay). Crea `ts_session` si falta o no es un UUID válido (componente
  `SessionCookies` de `shared`, sin cambios) y, en ese caso, devuelve el carrito vacío.
- Cada línea: `variantId` = SKU; `productId`, `productName`, `variantName`, `price` (precio **real
  de la variante**) e `image` salen de `catalog.api` (`CatalogApi.findVariants`) **al leer**; en BD
  solo se guardan sesión, SKU y cantidad (nunca precios ni nombres).
- `totalItems` = Σ cantidades; `subTotal` = Σ precio × cantidad; `tax` = `subTotal × 0.21`
  redondeado a 2 decimales `HALF_UP`; `total` = `subTotal + tax` (misma regla que el recibo,
  ADR 0011). El plan decide dónde vive la regla del IVA **sin** crear la dependencia `cart → order`.
- Orden estable de `items`: orden en que se añadió el SKU por primera vez.
- Criterio de demo: el front sigue funcionando igual (ficha → carrito → checkout → thanks) y la
  cookie aparece tras abrir el carrito.

### P2 — Añadir y quitar variantes
- `POST /api/v1/cart/items` con body `{ "sku": "CL-01-GR" }` → 200 `Cart` completo (D8):
  - Si el SKU ya está en el carrito, **suma 1** a su cantidad; si no, crea la línea con cantidad 1.
    Atómico en BD (p. ej. `INSERT … ON CONFLICT (session_id, sku) DO UPDATE SET quantity =
    cart_item.quantity + 1`): dos `POST` simultáneos del mismo SKU dejan cantidad 2.
  - Orden de comprobación: formato (400) → SKU inexistente en el catálogo, 404
    `VARIANT_NOT_FOUND` → límites (D9: línea nueva con 50 líneas ya en el carrito, o línea que
    pasaría de 99 unidades → 400 `VALIDATION_ERROR`) → stock (D6: 409 `OUT_OF_STOCK`). Ningún error
    modifica el carrito.
  - Stock desde la nueva operación de lectura de `inventory.api` (D3).
  - Validación (Bean Validation + `InputPatterns.CATALOG_ID` de `shared`): `sku` ausente o vacío,
    > 20 caracteres o con caracteres que no sean letras, dígitos ni guiones → 400
    `VALIDATION_ERROR` (el SKU no se refleja en la respuesta); un número/booleano JSON en `sku` o
    cuerpo ilegible → 400 `MALFORMED_REQUEST` (`JsonCoercionConfiguration`).
- `DELETE /api/v1/cart/items/{sku}` → quita **solo esa línea** (con toda su cantidad) y devuelve
  200 `Cart` completo (D8).
  - **Regresión .NET** con test: carrito con dos SKUs, se quita uno, el otro sigue con su cantidad.
  - SKU ausente del carrito (exista o no en el catálogo) → 200 idempotente con el carrito actual (D7).
  - `{sku}` validado como en `POST` → 400 `VALIDATION_ERROR`.
- Ambos crean `ts_session` si falta y operan sobre el carrito de esa sesión.

### P3 — Mini-cart
- `GET /api/v1/cart/mini` → 200 `{ "totalItems": number }` (D5; mismo nombre que `Cart.totalItems`,
  que el front usa como `cartCount`). Crea `ts_session` si falta (→ `0`).
- Las cuatro rutas, con sus errores, en Swagger UI.

## Restricción clave: `POST /orders` NO cambia (D1, D4)
- Sigue recibiendo las líneas que envía el front y aplicando las reglas de la ADR 0011 (precio de
  `catalog.api`, stock descontado por `inventory.api`, IVA, errores). No lee el carrito del
  servidor ni lo vacía; `order` no depende de `cart`.
- Hasta que el `CartService` del front consuma estos endpoints, el carrito visible sigue en
  `localStorage` y la diferencia precio "desde" / precio real (`AU-07-YE`: 4000 en el carrito del
  front, 5000 en el recibo) sigue existiendo en la UI. Se documenta, no se arregla aquí.

## Arquitectura (skills `hexagonal-architecture`, `modular-architecture`, `testing-strategy`, `api-contract`, `spring-boot-4-notes`)
- `cart` con `domain` (Java puro; puertos de salida en `domain.port.out`, p. ej. repositorio del
  carrito y consultas de catálogo y stock), `application` (casos de uso en `application.port.in`,
  `@Transactional` solo aquí), `infrastructure/web|persistence|config`. Controllers solo llaman
  casos de uso. Las reglas de suma, límites (D9) y stock (D6) son de dominio.
- Dependencias: `cart → catalog :: api, inventory :: api, shared` (hoy `cart → shared`). Actualizar
  `cart/package-info.java` y verificar con `ModularityTests` (`ApplicationModules.verify()`) que
  **no aparece ningún ciclo**: `catalog` e `inventory` no dependen de `cart`; `order` sigue con
  `catalog :: api, inventory :: api, shared`.
- Persistencia: migración Flyway **V7** (`V7__cart_schema.sql`; comprueba antes el último número en
  `main` y en las ramas abiertas). Tabla con prefijo `cart_` (propuesta `cart_item`: `session_id
  UUID`, `sku VARCHAR(20)`, `quantity INT CHECK (quantity BETWEEN 1 AND 99)`, `added_at`, PK
  `(session_id, sku)`), **sin FKs ni JOINs** a `catalog_*` ni `inventory_*`. `ddl-auto=validate`.
  `@Entity` solo en `infrastructure.persistence`; la web nunca devuelve entidades.
- Prueba primero, de dentro hacia fuera. Tests clave:
  - Unitarios de dominio: suma de cantidad al añadir un SKU existente; quitar un SKU deja los demás;
    límites (línea 51 → error, unidad 100 → error); regla de stock con la cantidad ya en el carrito;
    totales e IVA con redondeo (p. ej. subtotal 0,05 → tax 0,01).
  - `@WebMvcTest` de `CartController`: forma JSON de `Cart` y de `{ totalItems }`; 400 por SKU
    inválido en body y en path; 400 `MALFORMED_REQUEST` con `{ "sku": 123 }`; Set-Cookie cuando falta.
  - Integración con Testcontainers (PostgreSQL real): añadir → ver → mini → quitar con la misma
    cookie; otra cookie ve su propio carrito; 404 `VARIANT_NOT_FOUND`; 409 `OUT_OF_STOCK` con el SKU
    sembrado a 0 y al alcanzar el stock con añadidos sucesivos, sin cambiar el carrito; precio real
    de una variante con precio distinto del "desde" (`AU-07-YE` → 5000); dos `POST` simultáneos del
    mismo SKU → cantidad 2; `DELETE` de un SKU ausente → 200 sin cambios;
    **regresión .NET** (quitar un SKU no vacía el carrito).
  - Regresión de compatibilidad: `GET /cart` sigue respondiendo 200 y fijando `ts_session`;
    `POST /orders` con el body exacto del front sigue pasando sus tests sin cambios.

## Documentación que cambia en la misma spec (antes del código; regla de CLAUDE.md)
- **Constitución 1.4.1 → 1.5.0** (D2, aprobada): principio VI reescrito y Sync Impact Report.
- **ADR 0011**: sección "Actualización 2026-12-04" (D2): endpoints de carrito, dependencia
  `cart → catalog :: api, inventory :: api, shared`, operación de lectura de `InventoryApi` (D3),
  deuda de vaciado (D4). Corregir el texto que dice que la 005\* "cambia el front" con fecha
  2026-12-01.
- `docs/api-contract.md`: sección Cart con los 4 endpoints, `GET /cart` ya no "siempre vacío",
  `{ totalItems }` del mini-cart, límites (D9) y limitación conocida reescrita.
- `docs/requisitos.md`: funcional 4 (cerrado en backend, pendiente en front) y 6 (vaciado
  pendiente, D4); fila *Módulo Cart* de la tabla de desviaciones.
- `docs/backlog.md`: fila 005\* corregida (D1); deuda de vaciado del carrito ligada al `CartService`
  del front (D4); purga de carritos abandonados en la fila 010 con fecha 2026-12-15 (D10).

## Fuera de alcance
- Cualquier cambio en el front (`CartService`, mini-cart, eventos `checkout:cart-updated`).
- Cambiar `POST /orders` o `GET /orders/{id}`; vaciar el carrito al confirmar (D4).
- Reserva de stock al añadir; cambiar cantidad a un valor arbitrario (`PUT`/`PATCH`).
- Purga de carritos abandonados (D10, fila 010).
- Login, JWT, fusión de carritos entre sesiones.
