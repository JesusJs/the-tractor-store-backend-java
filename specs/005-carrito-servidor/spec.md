# Feature Specification: Carrito en servidor (cierra en el backend la desviación de la ADR 0011)

**Feature Branch**: `005-carrito-servidor`

**Created**: 2026-12-04

**Status**: Approved (2026-12-04)

**Input**: User description: "@docs/prompts/specify-005-carrito-servidor.md — Funcionalidad carrito en servidor (spec 005\* `carrito-servidor`, issue #7). Cierra en el backend la desviación temporal de la ADR 0011 (\"sin carrito en servidor\"); decisión del mentor en la issue #7: solo backend, el `CartService` del front queda fuera de alcance (issue del front #1). Como visitante anónimo quiero añadir variantes a mi carrito, quitar una y ver el carrito y el mini-cart con el precio real de cada variante y el stock comprobado, ligado a mi cookie de sesión y sin registrarme. Como frontend (no cambia) necesito que `GET /api/v1/cart` siga fijando `ts_session` y que `POST /api/v1/orders` siga aceptando las líneas que envío desde `localStorage`. Como equipo queremos cumplir la tabla *Módulo Cart* de la guía con precio y stock como autoridad del backend y cerrar la regresión .NET \"quitar un SKU vaciaba el carrito\". Decisiones D1–D10 aprobadas el 2026-12-04. P1 ver el carrito; P2 añadir y quitar; P3 mini-cart. Fuera de alcance: cambios en el front, cambiar `POST /orders` o vaciar el carrito al confirmar, reserva de stock, `PUT`/`PATCH` de cantidad, purga de carritos abandonados, login y fusión de carritos."

## Clarifications

### Session 2026-12-04

Sin `/speckit-clarify`: las decisiones D1–D10 de `docs/prompts/specify-005-carrito-servidor.md`,
aprobadas por el autor el 2026-12-04, son las clarificaciones de esta spec (tabla completa en
"Decisiones ya tomadas").

- Q: ¿`POST /orders` lee o vacía el carrito del servidor? → A: No; no cambia y sigue recibiendo
  las líneas del front (D1, FR-019).
- Q: ¿Cómo se registra el cambio del principio VI? → A: Enmienda MINOR de la constitución a 1.5.0
  y sección "Actualización 2026-12-04" en la ADR 0011 (D2, FR-026).
- Q: ¿De dónde sale el stock al añadir? → A: De una nueva operación de solo lectura de la cara
  pública del inventario; el descuento no cambia (D3, FR-012, FR-023).
- Q: ¿Se vacía el carrito al confirmar? → A: Fuera de alcance; deuda ligada al `CartService` del
  front (D4).
- Q: ¿Qué devuelve `GET /api/v1/cart/mini`? → A: `{ "totalItems": number }` (D5, FR-018).
- Q: ¿Qué regla de stock aplica al añadir? → A: `cantidad en carrito + 1 ≤ stock`; si no, 409
  `OUT_OF_STOCK` sin reservar stock (D6, FR-012).
- Q: ¿`DELETE` de un SKU que no está en el carrito? → A: 200 idempotente con el carrito actual
  (D7, FR-016).
- Q: ¿Qué responden `POST /cart/items` y `DELETE /cart/items/{sku}`? → A: 200 con el `Cart`
  completo (D8, FR-007, FR-015).
- Q: ¿Hay límites? → A: Máximo 50 líneas por carrito y 99 unidades por línea; superarlos → 400
  (D9, FR-011).
- Q: ¿Y los carritos abandonados? → A: Purga diferida a la fila 010 con fecha 2026-12-15 (D10).
- Q: ¿Con qué código y cuándo se rechazan los límites de D9? → A: 400 `VALIDATION_ERROR` (entrada
  no válida, no conflicto de estado). El límite de 50 líneas solo aplica a un SKU **nuevo** en el
  carrito: sumar una unidad a uno de los 50 ya presentes está permitido si no pasa de 99 (FR-011,
  escenario 6 de P2).
- Q: ¿En qué orden se comprueba un añadido y qué pasa ante un error? → A: formato → validación →
  catálogo (404 `VARIANT_NOT_FOUND`) → límites (400) → stock (409); ningún error modifica el
  carrito (FR-013, SC-004).
- Q: ¿`DELETE` idempotente valida el SKU? → A: Sí. La respuesta 200 idempotente (D7) solo aplica
  a un `{sku}` con formato válido, exista o no en el catálogo; un formato inválido → 400
  `VALIDATION_ERROR` (FR-016, FR-017).
- Q: ¿Qué pasa con una línea guardada cuyo SKU ya no está en el catálogo? → A: Se omite al leer
  (no se muestra ni cuenta en los totales) y no se borra (Edge Cases).
- Q: ¿Y un SKU del catálogo sin fila de stock? → A: Se trata como stock 0 → 409 `OUT_OF_STOCK`,
  **con una condición**: el plan MUST comprobar cómo responde hoy `POST /api/v1/orders` (ya en
  `main`) a un SKU del catálogo sin fila de stock y alinear `POST /api/v1/cart/items` con ese
  comportamiento; si difieren, manda el de `POST /orders` y se corrige este supuesto y el Edge
  Case correspondiente (FR-012).
- Q: ¿Qué se hace con campos extra en el cuerpo de `POST /cart/items` (`quantity`, `price`)? →
  A: Se ignoran; siempre se suma 1 y el precio sale del catálogo (Edge Cases).
- Q: ¿Sumar unidades a una línea existente cambia su posición en `items`? → A: No; el orden es
  el del primer añadido de cada SKU (FR-005).
- Q: ¿Un 400 de validación fija la cookie `ts_session`? → A: No. Se rechaza antes del controller,
  igual que en `POST /orders` (decisión del autor tras el plan, 2026-12-04; FR-002 y research R10).

## Contexto: qué cambia y qué no

Fuentes, en este orden: `.specify/memory/constitution.md` (1.4.1; II, IV y VI),
`docs/adr/0011-contrato-carrito-y-pedidos-segun-front.md`, `docs/adr/0004-api-v1-y-sesion-por-cookie.md`,
`docs/api-contract.md` (Convenciones, Error único, Cart, Order y Modelos), `docs/requisitos.md`
(funcionales 4 y 6, fila *Módulo Cart*), la fila 005\* de `docs/backlog.md` y la guía (sesión 2,
tabla *Módulo Cart*; el mentor escribe `/api/cart` como abreviatura de `/api/v1/cart`, ADR 0004).

Hechos comprobados en el front (solo lectura; no cambian en esta spec):

| Llamada / pieza | Qué hace el front hoy |
|---|---|
| `GET /api/v1/cart` (`loadCart()`) | Credenciales (`withCredentials`), `responseType: 'text'`; **ignora el cuerpo y los errores** y lee el carrito de `localStorage` (`tractor_cart`). Cualquier JSON válido con 200 es compatible; lo que no puede cambiar es que fije `ts_session` |
| `addToCart(sku)` / `removeFromCart(sku)` | Locales; devuelven `Observable<Cart>`. `removeFromCart` filtra **solo ese SKU** |
| `GET /cart/mini`, `POST /cart/items`, `DELETE /cart/items/{sku}` | **No los llama** |
| `placeOrder()` | Envía a `POST /api/v1/orders` las líneas de `localStorage` |
| Modelos | `Cart { items: CartItem[]; totalItems; subTotal; tax; total }`; `CartItem { productId; variantId /* SKU */; productName; variantName; price; quantity; image }`. El front usa `totalItems` como contador del mini-cart |

Consecuencia: los nuevos endpoints existen para cumplir la guía y quedar listos para el
`CartService` del front (issue del front #1); hasta entonces la interfaz sigue con `localStorage`
y con la diferencia precio "desde" / precio real (`AU-07-YE`: 4000 en el carrito del front, 5000
en el recibo). Se documenta; no se arregla aquí.

### Decisiones ya tomadas (aprobadas por el autor el 2026-12-04)

| # | Decisión |
|---|---|
| D1 | `POST /orders` **no cambia**: sigue recibiendo las líneas del front, no lee el carrito del servidor ni lo vacía. Se corrige la fila 005\* de `docs/backlog.md`. |
| D2 | Enmienda MINOR de la constitución a **1.5.0**: el principio VI pasa a "carrito en servidor en el backend, ligado a `ts_session`; el front sigue con `localStorage` hasta su issue #1". Se registra en la ADR 0011 con una sección "Actualización 2026-12-04". |
| D3 | La cara pública del inventario gana una operación **de solo lectura** del stock por SKU; el descuento de stock existente no cambia. |
| D4 | Vaciar el carrito al confirmar queda **fuera de alcance** (el evento `OrderPlaced` no lleva sesión y el front no usa el carrito del servidor); se registra como deuda ligada al `CartService` del front. `cart` no escucha `OrderPlaced` y `order` no depende de `cart`. |
| D5 | `GET /api/v1/cart/mini` → `{ "totalItems": number }`. |
| D6 | Al añadir se exige `cantidad en carrito + 1 ≤ stock`; si no, 409 `OUT_OF_STOCK` y el carrito no cambia. No se reserva stock. |
| D7 | `DELETE` de un SKU que no está en el carrito → 200 idempotente con el carrito actual. |
| D8 | `POST /cart/items` y `DELETE /cart/items/{sku}` → 200 con el `Cart` completo. |
| D9 | Límites: máximo **50 líneas** por carrito y **99 unidades** por línea; superarlos → 400. |
| D10 | Purga de carritos abandonados diferida a la fila 010 con fecha **2026-12-15**. |

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Ver el carrito de mi sesión (Priority: P1)

Un visitante anónimo abre el carrito. El backend le asigna (o reconoce) su sesión por cookie y le
devuelve su carrito con cada variante a su **precio real**, la cantidad, el número total de
unidades, el subtotal, el IVA y el total. Si es la primera vez, el carrito está vacío. El front
actual sigue funcionando igual porque solo necesita la cookie.

**Why this priority**: es el MVP y mantiene la compatibilidad con el front (la cookie que liga los
pedidos). Sin él, P2 y P3 no tienen dónde leer. Se puede demostrar solo (carrito vacío con cookie
nueva, o carrito sembrado para una sesión).

**Independent Test**: sin cookie, se pide el carrito → 200 con carrito vacío y cookie nueva; con
la BD sembrada con líneas para una sesión, se pide el carrito con esa cookie → líneas con precio
real y totales correctos. Con el front sin cambios, el recorrido ficha → carrito → checkout →
gracias sigue funcionando y la cookie aparece tras abrir el carrito.

**Acceptance Scenarios**:

1. **Given** una petición sin cookie `ts_session`, **When** se pide `GET /api/v1/cart`, **Then**
   responde 200 `{ items: [], totalItems: 0, subTotal: 0, tax: 0, total: 0 }` y fija una cookie
   `ts_session` nueva.
2. **Given** una cookie `ts_session` que no es un UUID válido, **When** se pide el carrito,
   **Then** se fija una cookie nueva y se devuelve el carrito vacío (nunca el de otra sesión).
3. **Given** una sesión con `CL-01-GR` × 2 y `AU-07-YE` × 1 guardados, **When** se pide el
   carrito con esa cookie, **Then** `items` contiene las dos líneas en el orden en que se añadió
   cada SKU por primera vez, cada una con `variantId` = SKU, `productId`, `productName`,
   `variantName`, `image` y `price` del catálogo (`AU-07-YE` → 5000, no el "desde" 4000),
   `totalItems` = 3, `subTotal` = Σ precio × cantidad, `tax` = `subTotal × 0,21` redondeado a 2
   decimales con mitades hacia arriba y `total` = `subTotal + tax`.
4. **Given** una sesión con un carrito con líneas, **When** otra cookie pide el carrito, **Then**
   ve el suyo (vacío si no tiene líneas), nunca el de la primera sesión.
5. **Given** el front sin modificar, **When** el visitante recorre ficha → carrito → checkout →
   gracias, **Then** todo funciona como antes y `POST /api/v1/orders` acepta las líneas que envía
   desde `localStorage` sin cambios.

---

### User Story 2 - Añadir y quitar variantes (Priority: P2)

El visitante añade una variante a su carrito: si ya estaba, suma una unidad; si no, crea la línea
con una unidad. Antes de aceptar, el backend comprueba que la variante existe en el catálogo, que
no se superan los límites del carrito y que hay stock para la cantidad resultante. El visitante
puede quitar una variante concreta, que desaparece con toda su cantidad sin afectar a las demás
(regresión del backend .NET: "quitar un SKU vaciaba el carrito").

**Why this priority**: es el comportamiento central de la tabla *Módulo Cart* de la guía y cierra
la regresión .NET; depende de P1 para leer el carrito resultante.

**Independent Test**: con una cookie, se añade un SKU dos veces, otro una vez y se quita el
primero; el carrito final tiene solo el segundo con cantidad 1. Se prueban un SKU inexistente,
uno agotado, los límites y dos añadidos simultáneos del mismo SKU.

**Acceptance Scenarios**:

1. **Given** un carrito vacío, **When** se hace `POST /api/v1/cart/items` con `{ "sku": "CL-01-GR" }`,
   **Then** responde 200 con el `Cart` completo y una línea `CL-01-GR` con cantidad 1.
2. **Given** un carrito con `CL-01-GR` × 1 y stock suficiente, **When** se añade otra vez
   `CL-01-GR`, **Then** la línea pasa a cantidad 2 (no se crea una segunda línea).
3. **Given** un SKU con formato válido que no existe en el catálogo, **When** se añade, **Then**
   responde 404 `VARIANT_NOT_FOUND` y el carrito no cambia.
4. **Given** un SKU con stock 0, **When** se añade, **Then** responde 409 `OUT_OF_STOCK` y el
   carrito no cambia.
5. **Given** un SKU con stock 2 y el carrito con 2 unidades de ese SKU, **When** se añade otra
   vez, **Then** responde 409 `OUT_OF_STOCK` y la línea sigue con 2.
6. **Given** un carrito con 50 líneas, **When** se añade un SKU que no está en él, **Then**
   responde 400 `VALIDATION_ERROR` y el carrito no cambia; añadir uno de los 50 ya presentes (con
   stock y por debajo de 99) sí se acepta.
7. **Given** una línea con 99 unidades, **When** se añade otra vez ese SKU, **Then** responde 400
   `VALIDATION_ERROR` y la línea sigue con 99.
8. **Given** un cuerpo sin `sku`, con `sku` vacío, de más de 20 caracteres o con caracteres que no
   sean letras, dígitos ni guiones, **When** se añade, **Then** responde 400 `VALIDATION_ERROR`
   sin reflejar el SKU recibido en la respuesta.
9. **Given** un cuerpo con `{ "sku": 123 }` (número o booleano JSON) o ilegible, **When** se
   añade, **Then** responde 400 `MALFORMED_REQUEST`.
10. **Given** un carrito vacío y stock suficiente, **When** llegan a la vez dos añadidos del mismo
    SKU con la misma cookie, **Then** ambos responden 200 y la línea queda con cantidad 2.
11. **Given** un carrito con `CL-01-GR` × 2 y `CL-02-BL` × 1, **When** se hace
    `DELETE /api/v1/cart/items/CL-01-GR`, **Then** responde 200 con un `Cart` que solo contiene
    `CL-02-BL` × 1 (**regresión .NET**: el resto del carrito no se vacía).
12. **Given** un SKU que no está en el carrito (exista o no en el catálogo), **When** se borra,
    **Then** responde 200 con el carrito actual sin cambios.
13. **Given** un `{sku}` en la ruta de más de 20 caracteres o con caracteres no permitidos,
    **When** se borra, **Then** responde 400 `VALIDATION_ERROR`.
14. **Given** una petición de añadir o quitar sin cookie (o con una cookie inválida), **When** se
    procesa, **Then** se fija una cookie `ts_session` nueva y la operación actúa sobre el carrito
    de esa sesión nueva.

---

### User Story 3 - Mini-cart (Priority: P3)

La cabecera de la tienda muestra cuántas unidades hay en el carrito sin necesitar el carrito
completo.

**Why this priority**: completa la tabla de la guía y es un resumen derivado de P1/P2; aporta poco
valor por sí solo y el front actual no lo consume.

**Independent Test**: con una cookie cuyo carrito tiene 2 + 1 unidades, el mini-cart devuelve 3;
sin cookie devuelve 0 y fija la cookie. Las cuatro rutas aparecen en la documentación interactiva.

**Acceptance Scenarios**:

1. **Given** un carrito con `CL-01-GR` × 2 y `CL-02-BL` × 1, **When** se pide
   `GET /api/v1/cart/mini`, **Then** responde 200 `{ "totalItems": 3 }`, igual al `totalItems`
   del carrito completo.
2. **Given** una petición sin cookie, **When** se pide el mini-cart, **Then** responde 200
   `{ "totalItems": 0 }` y fija `ts_session`.
3. **Given** la documentación interactiva de la API, **When** se abre, **Then** las cuatro rutas
   del carrito aparecen con su descripción, respuestas y errores.

---

### Edge Cases

- Cookie `ts_session` inválida en cualquiera de las cuatro rutas: se sustituye por una nueva y se
  opera sobre un carrito vacío; nunca se reutiliza el valor recibido. Excepción: un 400 de
  validación o de cuerpo ilegible responde sin `Set-Cookie` (FR-002).
- SKU con mayúsculas/minúsculas distintas del catálogo (`cl-01-gr`): la comparación es exacta,
  así que es un SKU inexistente → 404 `VARIANT_NOT_FOUND` (igual que en inventario y pedidos).
- Varias condiciones de error a la vez: se comprueba en este orden y se devuelve la primera:
  forma del cuerpo (400 `MALFORMED_REQUEST`) → validación del SKU (400 `VALIDATION_ERROR`) → SKU
  inexistente en el catálogo (404 `VARIANT_NOT_FOUND`) → límites del carrito (400
  `VALIDATION_ERROR`) → stock (409 `OUT_OF_STOCK`). Ningún error modifica el carrito.
- SKU existente en el catálogo sin fila de stock (no debería ocurrir: el dataset de stock cubre
  todos): se trata como stock 0 → 409 `OUT_OF_STOCK`, alineado con lo que responda hoy
  `POST /orders` en ese caso; si difiere, manda `POST /orders` (Clarifications 2026-12-04).
- El stock baja después de añadir (otro visitante confirma un pedido): el carrito no se corrige
  ni se revalida al leerlo; la validación definitiva sigue siendo la de `POST /orders` (D6, sin
  reserva).
- Línea guardada cuyo SKU ya no está en el catálogo al leer (no ocurre con el catálogo actual, que
  solo cambia por migraciones): la línea no se muestra ni cuenta en los totales, y no se borra.
- Quitar el último SKU del carrito: responde 200 con el carrito vacío y totales a 0.
- `POST /orders` tras usar el carrito del servidor: el pedido se crea con las líneas que envía el
  cliente y el carrito del servidor **no** se vacía (D1, D4).
- Cuerpo de `POST /cart/items` con campos extra (p. ej. `quantity` o `price`): se ignoran; siempre
  se suma 1 y el precio sale del catálogo.
- Cuerpo de más de 64 KB: 413 `PAYLOAD_TOO_LARGE`, como en el resto de la API (ADR 0012).
- Base de datos caída: 500 `INTERNAL_ERROR` sin detalles internos; el carrito no queda a medias.

## Requirements *(mandatory)*

### Functional Requirements

**Ver el carrito (P1)**

- **FR-001**: `GET /api/v1/cart` MUST responder 200 con un `Cart` con la forma del contrato y las
  líneas guardadas para la sesión de la cookie (vacío si no tiene).
- **FR-002**: Las cuatro rutas del carrito MUST fijar la cookie `ts_session` cuando falta o no es
  un UUID válido, con el componente de sesión compartido existente y sin cambiar sus atributos
  (`HttpOnly`, `SameSite=Lax`, `Path=/`, `Secure` en producción); en ese caso operan sobre el
  carrito vacío de la sesión nueva. Un 400 de validación o de cuerpo ilegible (`VALIDATION_ERROR`
  del SKU o `MALFORMED_REQUEST`) **no** fija la cookie, porque se rechaza antes de llegar al
  controller, igual que en `POST /orders`. Las demás respuestas sí la fijan (200, 404, 409 y 500, y
  también el 400 de límites, que nace en el dominio).
- **FR-003**: Cada línea MUST mostrar `variantId` = SKU y `productId`, `productName`,
  `variantName`, `price` (precio **real de la variante**) e `image` obtenidos del catálogo **en el
  momento de leer**. El carrito guardado MUST contener solo sesión, SKU, cantidad y momento del
  primer añadido; nunca precios ni nombres.
- **FR-004**: `totalItems` MUST ser la suma de cantidades; `subTotal` = Σ precio × cantidad;
  `tax` = `subTotal × 0,21` redondeado a 2 decimales con mitades hacia arriba; `total` =
  `subTotal + tax`. Es la misma regla que el recibo de pedidos (ADR 0011) y MUST aplicarse sin
  que el carrito dependa del módulo de pedidos.
- **FR-005**: `items` MUST ordenarse por el momento en que se añadió cada SKU por primera vez; sumar
  unidades a una línea existente no cambia su posición.
- **FR-006**: Cada sesión MUST ver solo su propio carrito.

**Añadir (P2)**

- **FR-007**: `POST /api/v1/cart/items` con `{ "sku": "<SKU>" }` MUST sumar 1 a la línea del SKU si
  ya existe o crearla con cantidad 1, y responder 200 con el `Cart` completo (D8).
- **FR-008**: La suma MUST ser atómica: añadidos simultáneos del mismo SKU en la misma sesión no
  pueden perder unidades (dos añadidos → cantidad 2).
- **FR-009**: `sku` MUST validarse: obligatorio, no vacío, de hasta 20 caracteres y solo letras,
  dígitos y guiones (el patrón compartido de identificadores de catálogo); si no → 400
  `VALIDATION_ERROR` sin reflejar el valor recibido. Un número, decimal o booleano JSON en `sku`,
  o un cuerpo ilegible → 400 `MALFORMED_REQUEST`.
- **FR-010**: Un SKU que no existe en el catálogo MUST responder 404 `VARIANT_NOT_FOUND`.
- **FR-011**: Límites (D9): añadir una línea nueva a un carrito con 50 líneas, o una unidad a una
  línea con 99, MUST responder 400 `VALIDATION_ERROR`.
- **FR-012**: Stock (D6): si `cantidad en carrito + 1 > stock` del SKU MUST responder 409
  `OUT_OF_STOCK`. El stock se consulta con una operación de **solo lectura** de la cara pública del
  inventario (D3); añadir al carrito no reserva ni descuenta stock.
- **FR-013**: Las comprobaciones MUST seguir el orden formato → validación → catálogo → límites →
  stock, y ningún error MUST modificar el carrito.
- **FR-014**: Las reglas de suma de cantidad, límites y stock MUST ser reglas del modelo de dominio
  del carrito, comprobables sin base de datos ni framework.

**Quitar (P2)**

- **FR-015**: `DELETE /api/v1/cart/items/{sku}` MUST quitar **solo** la línea de ese SKU, con toda
  su cantidad, y responder 200 con el `Cart` completo (D8); las demás líneas no cambian
  (regresión .NET).
- **FR-016**: Si el SKU no está en el carrito (exista o no en el catálogo) MUST responder 200 con el
  carrito actual sin cambios (D7).
- **FR-017**: `{sku}` MUST validarse como en FR-009 → 400 `VALIDATION_ERROR`.

**Mini-cart (P3)**

- **FR-018**: `GET /api/v1/cart/mini` MUST responder 200 `{ "totalItems": number }` (D5), con el
  mismo valor que `totalItems` del carrito completo (0 si está vacío).

**Compatibilidad**

- **FR-019**: `POST /api/v1/orders` y `GET /api/v1/orders/{id}` MUST NOT cambiar (D1): el pedido
  sigue usando las líneas del cuerpo, no lee el carrito del servidor ni lo vacía. Sus tests
  existentes, incluido el del cuerpo exacto del front, MUST seguir pasando sin modificarse. El
  helper de datos `OrderTestData` puede delegar la extracción del seed de stock en el helper común
  `testsupport.StockSeed`, en un paquete de test fuera de `com.tractorstore` (analyze, M2); ninguna clase `*Test`/`*IT` de pedidos cambia.
- **FR-020**: `GET /api/v1/cart` MUST seguir respondiendo 200 con un JSON válido y fijando la
  cookie para el front actual, que ignora el cuerpo.

**Datos y arquitectura**

- **FR-021**: El carrito MUST pertenecer en exclusiva al módulo `cart`: tablas con prefijo `cart_`,
  creadas por una migración versionada nueva (la siguiente libre es V7), sin claves foráneas ni
  JOINs a tablas de otros módulos. La cantidad guardada MUST estar entre 1 y 99 y cada sesión
  tiene como mucho una línea por SKU.
- **FR-022**: El módulo `cart` MUST depender solo de las caras públicas de `catalog` e `inventory`
  y del módulo `shared`; MUST NOT aparecer ningún ciclo (`catalog` e `inventory` no dependen de
  `cart`; `order` no depende de `cart`; `cart` no escucha `OrderPlaced`). La verificación de
  modularidad existente MUST pasar con esas dependencias declaradas.
- **FR-023**: La cara pública del inventario MUST ofrecer una consulta de solo lectura del stock por
  SKU (D3); la operación de descuento existente no cambia.
- **FR-024**: Las respuestas MUST ser objetos de intercambio propios, nunca entidades de
  persistencia.

**Documentación (antes del código)**

- **FR-025**: Las cuatro rutas MUST aparecer en la documentación interactiva de la API con
  descripción, respuestas y errores.
- **FR-026**: En la misma spec y antes del código MUST actualizarse: la constitución a **1.5.0**
  (principio VI, `ClockConfiguration` en la lista de `shared` del principio II y Sync Impact
  Report; D2 y research R9); la ADR 0011 con "Actualización 2026-12-04" (endpoints, dependencia
  `cart → catalog :: api, inventory :: api, shared`, lectura de stock de D3, deuda de vaciado de
  D4, `ErrorKind.INVALID` para los 400 de dominio de research R7) y la corrección del texto que dice que la 005\* "cambia el front" con fecha
  2026-12-01; `docs/api-contract.md` (sección Cart con los 4 endpoints, `GET /cart` ya no
  "siempre vacío", `{ totalItems }`, límites de D9 y limitación conocida reescrita);
  `docs/requisitos.md` (funcional 4 cerrado en backend y pendiente en front; funcional 6 con el
  vaciado pendiente; fila *Módulo Cart*); `docs/backlog.md` (fila 005\* corregida según D1, deuda
  de vaciado ligada al `CartService` del front, purga de carritos abandonados en la fila 010 con
  fecha 2026-12-15).

### Key Entities

- **Cart** (carrito de una sesión): sesión y lista ordenada de líneas. Sabe añadir una unidad de un
  SKU aplicando límites y stock, quitar un SKU y calcular sus totales a partir de los precios del
  catálogo.
- **CartLine**: SKU, cantidad (1–99) y momento del primer añadido. No guarda precio ni nombres.
- **Session**: identificador anónimo (UUID) de la cookie `ts_session`; no se persiste como entidad
  propia.
- **Vista de variante** (de la cara pública del catálogo, ya existente): SKU, id y nombre de
  producto, nombre de variante, precio real e imagen.
- **Stock por SKU** (de la cara pública del inventario, nueva operación de lectura): SKU y unidades
  disponibles.
- **Resumen de mini-cart**: `totalItems`.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Con el front sin modificar contra el backend en local, el recorrido ficha → carrito →
  checkout → gracias se completa sin errores de red ni de consola, y la cookie de sesión aparece
  tras abrir el carrito.
- **SC-002**: En el 100 % de los carritos de prueba, el precio de cada línea es el real de la
  variante (incluido `AU-07-YE` a 5000) y subtotal, IVA y total coinciden con los calculados a
  mano, incluidos los casos de redondeo (subtotal 0,05 → IVA 0,01).
- **SC-003**: Quitar un SKU de un carrito con varios deja el resto intacto en el 100 % de las
  pruebas (regresión .NET cerrada con un test automático).
- **SC-004**: En el 100 % de los añadidos rechazados (SKU inválido, inexistente, límites o sin
  stock) el carrito queda exactamente igual que antes.
- **SC-005**: Dos añadidos simultáneos del mismo SKU dejan siempre la cantidad 2.
- **SC-006**: Ninguna sesión ve ni modifica el carrito de otra en el 100 % de las pruebas.
- **SC-007**: Ver, añadir, quitar y consultar el mini-cart responden en menos de 1 segundo cada uno
  en local.
- **SC-008**: Los tests existentes de pedidos pasan sin modificarse y la verificación de
  modularidad no detecta ningún ciclo.

## Assumptions

- **Contrato**: se amplía `docs/api-contract.md` con las cuatro rutas de la guía y la forma
  `{ totalItems }` (D5), aprobadas el 2026-12-04 y registradas en la ADR 0011 (D2), como exige el
  principio I. No se crea ningún código de error nuevo: se reutilizan `VALIDATION_ERROR`,
  `MALFORMED_REQUEST`, `VARIANT_NOT_FOUND` y `OUT_OF_STOCK`.
- **Límites por encima de D9 como 400**: superar 50 líneas o 99 unidades es una entrada no válida,
  no un conflicto de estado, por eso usa `VALIDATION_ERROR` (D9) y se comprueba después del
  catálogo y antes del stock.
- **Sin reserva de stock**: el stock puede cambiar entre añadir y confirmar; `POST /orders` sigue
  siendo la validación definitiva (D6).
- **Catálogo estable**: el catálogo solo cambia por migraciones, así que una línea con un SKU
  desaparecido es un caso teórico (se omite al leer, ver Edge Cases).
- **Vaciado al confirmar (D4)**: el requisito funcional 6 de la guía ("al confirmar, el carrito se
  vacía") queda pendiente y registrado como deuda hasta que el `CartService` del front consuma
  estos endpoints.
- **Carritos abandonados (D10)**: se conservan sin límite hasta la purga de la fila 010
  (2026-12-15).
- **Dependencias**: catálogo de la spec 002 (precios por variante, `findVariants`), inventario y
  sesión de la spec 004\*, validación técnica de entrada y límite de cuerpo de `shared` (ADR 0009,
  0011 y 0012), migraciones V1–V6 ya en `main`.
- **Fuera de alcance**: cualquier cambio en el front (`CartService`, mini-cart, eventos
  `checkout:cart-updated`); cambiar `POST /orders` o `GET /orders/{id}`; vaciar el carrito al
  confirmar; reserva de stock; fijar una cantidad arbitraria (`PUT`/`PATCH`); purga de carritos
  abandonados; login, JWT y fusión de carritos entre sesiones.
