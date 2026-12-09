# Research: Carrito en servidor (005\*)

Fase 0 del plan. Cada decisión sigue el formato Decisión / Razón / Alternativas. Hechos comprobados
en el código de `main` (2026-12-04) salvo que se diga otra cosa.

## R1. Dónde se guarda el carrito y qué se guarda

- **Decisión**: dos tablas del módulo `cart` en `V7__cart_schema.sql`:
  `cart_cart (session_id UUID PK)` y `cart_line (session_id → cart_cart, sku, quantity, added_at;
  PK (session_id, sku))`. La línea guarda **solo** SKU, cantidad (1–99) y momento del primer
  añadido. Nada de precios ni nombres (FR-003).
- **Razón**: FR-021 (prefijo `cart_`, sin FKs a otros módulos, una línea por SKU y sesión,
  cantidad 1–99 con `CHECK`). La PK compuesta hace cumplir "una línea por SKU" en la BD. La fila
  `cart_cart` es el punto de bloqueo de la sesión (R2).
- **Alternativas**: una sola tabla `cart_line` (sin punto de bloqueo cuando el carrito está vacío,
  R2); guardar precio y nombre en la línea (contradice FR-003 y el principio IV); una columna
  `updated_at` para la purga de la fila 010 (YAGNI: `max(added_at)` sirve como aproximación y la
  purga añadirá su propia migración si la necesita).

## R2. Concurrencia: añadidos simultáneos de la misma sesión (FR-008, SC-005)

- **Decisión**: bloqueo pesimista por sesión. `AddCartItemService`, en su transacción, llama a
  `CartRepository.lockOrCreate(session)`. El adaptador ejecuta
  `INSERT INTO cart_cart (session_id) VALUES (:s) ON CONFLICT DO NOTHING` y después
  `SELECT … FROM cart_cart WHERE session_id = :s FOR NO KEY UPDATE` (Spring Data
  `@Lock(PESSIMISTIC_WRITE)`; en PostgreSQL Hibernate emite `FOR NO KEY UPDATE`, no `FOR UPDATE`,
  comprobado en el log SQL el 2026-12-09), y carga las líneas. El dominio aplica la regla y el adaptador guarda. `RemoveCartItemService` usa
  `lock(session)`, que bloquea sin crear: si no hay carrito, no escribe nada.
- **Razón**: en `READ COMMITTED` (el nivel por defecto), el segundo `INSERT … ON CONFLICT` espera al
  commit del primero, y el `SELECT … FOR NO KEY UPDATE` espera al bloqueo y después lee las líneas ya
  confirmadas. Así dos añadidos del mismo SKU dejan cantidad 2. Además protege el límite de 50
  líneas con dos SKUs nuevos a la vez, y las reglas siguen en el agregado (FR-014). El bloqueo es de
  una fila por sesión, sin contención entre sesiones distintas.
- **Alternativas**:
  - `INSERT … ON CONFLICT (session_id, sku) DO UPDATE SET quantity = quantity + 1 WHERE …`: es
    atómico, pero lleva los límites y el stock al SQL (rompe FR-014) y no protege el límite de
    líneas.
  - Bloqueo optimista (`@Version` en `cart_cart`): necesita reintentos en el caso de uso. Más
    código y peor con ráfagas.
  - `pg_advisory_xact_lock(hashtext(:session))`: no necesita tabla, pero es SQL nativo opaco y las
    colisiones de hash serializan sesiones ajenas.
  - Nivel `SERIALIZABLE`: obliga a reintentar fallos de serialización.
- **Cómo se comprueba** (aprobado por el autor el 2026-12-04): `CartConcurrencyIT`, con
  `@RepeatedTest` y el mismo esquema que `OrderConcurrencyIT`: dos hilos, un latch `ready` y otro
  `start`, y cada `Future` se recoge con `get` con *timeout* para que un bloqueo no deje el build
  colgado.
  - **Caso obligatorio**: dos `POST /cart/items` simultáneos del mismo SKU con la misma cookie →
    ambos 200 y la línea queda con **2 unidades** (FR-008, SC-005).
  - **Caso adicional**: 49 líneas + dos SKUs nuevos a la vez → uno 200 y otro 400, y quedan 50
    líneas.

## R3. Persistencia JPA del agregado

- **Decisión**: `CartEntity` (`@Table(name = "cart_cart")`, `@Id UUID sessionId`) con
  `@ElementCollection @CollectionTable(name = "cart_line", joinColumns = @JoinColumn(name = "session_id"))`
  de `CartLineEmbeddable (sku, quantity, addedAt)`. Sin `@OrderColumn`: el orden lo da `added_at`
  (R4). El adaptador mapea entidad ↔ `Cart` en los dos sentidos. El `Jpa*Repository` tiene un
  `@Modifying @Query(nativeQuery = true)` para el `INSERT … ON CONFLICT DO NOTHING` y un método
  `@Lock(PESSIMISTIC_WRITE)` para el `SELECT … FOR NO KEY UPDATE`.
- **Razón**: es el mismo patrón que `OrderEntity`/`order_line`, y cumple la regla ArchUnit de
  prefijos (`@ElementCollection` con `@CollectionTable` explícita). Al cambiar la colección,
  Hibernate borra y vuelve a insertar las líneas de la sesión. Con un máximo de 50 líneas el coste
  es despreciable, y `added_at` se conserva porque viaja en el embebido.
- **Alternativas**: `@OneToMany` con entidad `CartLineEntity` y PK compuesta (`@IdClass`): más
  clases y la misma semántica. `JdbcTemplate` en el adaptador: rompe la homogeneidad con el resto de
  módulos.
- **Riesgo**: con un `List` sin `@OrderColumn`, Hibernate trata la colección como *bag*.
  `CartPersistenceIT` comprueba que el borrado y la reinserción respetan la PK `(session_id, sku)`
  dentro de una misma transacción.

## R4. Orden de `items` (FR-005)

- **Decisión**: el agregado mantiene las líneas en orden de primer añadido. Una línea nueva se añade
  al final y sumar unidades no la mueve. Al cargar, el adaptador ordena por `added_at` y desempata
  por `sku`. `addedAt` se trunca a microsegundos (la precisión de `TIMESTAMPTZ`).
- **Razón**: FR-005 y el escenario 3 de P1. Con el bloqueo de R2, dos líneas de una misma sesión
  no pueden escribirse en paralelo, así que un empate exacto a nivel de microsegundo es muy
  improbable. El desempate por SKU lo hace determinista de todos modos.
- **Alternativas**: columna `position` (no es "momento del primer añadido" como pide FR-003, y
  exige renumerar al quitar).

## R5. SKU del catálogo sin fila de stock (condición de la spec)

- **Hecho comprobado**: en `PlaceOrderService.decreaseStock`, `inventory.decreaseStock(sku, qty)`
  devuelve `false` cuando el SKU no tiene fila (`UPDATE … WHERE sku = :sku AND stock >= :qty` no
  afecta filas, `InventoryApi` lo documenta), y el servicio lanza `OutOfStockException` → **409
  `OUT_OF_STOCK`**. El catálogo ya ha validado antes el SKU (404 solo si no está en el catálogo).
- **Decisión**: `POST /cart/items` hace lo mismo. `InventoryApi.availableUnits(sku)` devuelve `0`
  si no hay fila, y el dominio responde 409 `OUT_OF_STOCK`. El supuesto de la spec y su Edge Case
  **no cambian**.
- **Alternativas**: devolver `OptionalInt` y decidir en `cart` (más ramas para el mismo
  resultado); 404 `VARIANT_NOT_FOUND`, como `GET /inventory/{sku}` (difiere de `POST /orders`, al
  que la spec da prioridad).

## R6. Lectura de stock en `inventory.api` (D3, FR-023)

- **Decisión**: `InventoryApi` gana `int availableUnits(String sku)`: unidades disponibles, `0` si
  no hay fila, solo lectura y sin excepciones de negocio. Se implementa con un método nuevo en
  `GetStockUseCase` (`availableUnits`, sobre `StockRepository.findBySku`), al que delega
  `InventoryApiAdapter`. `decreaseStock` no cambia.
- **Razón**: es el mismo estilo que `decreaseStock` (tipos del JDK, sin excepciones, decide quien
  llama). Se une a la transacción de `AddCartItemService` (`GetStockService` es
  `@Transactional(readOnly = true)` con propagación `REQUIRED`, así que participa en la del
  llamante).
- **Alternativas**: exponer `StockItem` en la `api` (es un tipo de dominio: lo prohíbe la regla
  `API_DOES_NOT_EXPOSE_INTERNALS`); un record `StockView` (una clase más para un entero);
  `boolean canServe(sku, qty)` (oculta el dato y obliga a calcular `cantidad + 1` fuera del dominio
  del carrito).

## R7. Límites D9 como 400 `VALIDATION_ERROR` desde el dominio

- **Decisión**: `shared.error.ErrorKind` gana `INVALID`, con una base abstracta
  `InvalidRequestException` (Java puro). `GlobalExceptionHandler` traduce `INVALID` → 400 con el
  `code` de la excepción. `cart.domain.exception.CartLimitExceededException` usa
  `code = "VALIDATION_ERROR"`, sin `details`, y un mensaje fijo que no refleja el SKU
  (`"Cart line limit reached"` / `"Line quantity limit reached"`).
- **Razón**: los límites dependen del estado del carrito, así que solo el dominio puede
  comprobarlos (FR-014). La spec los clasifica como entrada no válida (400) y no como conflicto. El
  principio II ya admite en `shared` la jerarquía de errores, y no hay código de error nuevo en el
  contrato (`VALIDATION_ERROR` existe). El `switch` de `handleBusiness` es exhaustivo sobre el enum,
  así que el compilador obliga a mapear el valor nuevo.
- **Registro** (aprobado por el autor el 2026-12-04): la Actualización 2026-12-04 de la ADR 0011
  menciona `ErrorKind.INVALID` e `InvalidRequestException` como ampliación de la jerarquía de
  errores de `shared` (FR-026).
- **Alternativas**: modelar los límites como `ConflictException` (409; contradice D9 y la
  Clarification); lanzar desde el caso de uso un `ResponseStatusException` (Spring en
  `application`, lo prohíbe ArchUnit); validar el límite en el controller (no conoce el carrito).

## R8. Orden de comprobaciones y transacción del añadido (FR-013, SC-004)

- **Decisión**:
  1. Forma del cuerpo y validación del SKU (Spring, antes del controller): 400 `MALFORMED_REQUEST`
     o `VALIDATION_ERROR`.
  2. Controller: `sessionCookies.resolveOrIssue` y después el caso de uso.
  3. `AddCartItemService` (`@Transactional`):
     - `catalog.findVariants([sku])`; si está vacío → 404 `VARIANT_NOT_FOUND`.
     - `lockOrCreate(session)`.
     - `inventory.availableUnits(sku)`.
     - `cart.add(sku, available, now)`: dentro, primero límites (400) y después stock (409).
     - `save`, y se pinta la respuesta con `CartPricing`.
- **Razón**: es el orden de la spec. El catálogo se consulta antes del bloqueo para no bloquear por
  un SKU inexistente. Cualquier excepción revierte la transacción, **incluida la fila `cart_cart`
  recién insertada**, así que ningún error deja rastro (SC-004).
- **Alternativas**: leer el stock solo cuando pasan los límites (ahorra una consulta en un caso
  raro a costa de partir la regla entre dominio y servicio).

## R9. Reloj para `addedAt`

- **Decisión** (decisión del autor, 2026-12-04): el único bean `Clock` (`Clock.systemUTC()`) pasa a
  una clase nueva, `shared.infrastructure.config.ClockConfiguration`, junto a
  `ProdEnvironmentConfiguration`. Se borra `order.infrastructure.config.OrderClockConfiguration`.
  `PlaceOrderService` y `AddCartItemService` reciben el reloj por constructor, y sus tests unitarios
  siguen usando `Clock.fixed`. El dominio recibe un `Instant`, nunca un `Clock`.
  `ClockConfiguration` se añade a la lista cerrada de `shared` del principio II en la misma
  enmienda 1.5.0 (FR-026).
- **Razón**:
  - Dos beans `Clock` rompen la inyección por tipo de `PlaceOrderService`, porque el nombre del
    parámetro (`clock`) no coincide con `orderClock`. Desempatar con `@Qualifier` en `application`
    lo prohíbe la regla `APPLICATION_USES_ONLY_SERVICE_AND_TRANSACTIONAL`.
  - Si `cart` reutilizara el bean de `order`, tendría un acoplamiento que Modulith no ve.
  - El reloj es técnico y transversal, que es justo lo que admite `shared`. `order` y `cart` ya
    declaran `shared` en `allowedDependencies`.
  - En `@ApplicationModuleTest(ALL_DEPENDENCIES)`, `shared` entra como dependencia de `order`, así
    que el bean está disponible en el contexto reducido.
- **Verificación obligatoria**: `OrderPlacedEventIT` (`@ApplicationModuleTest(ALL_DEPENDENCIES)`)
  y el resto de IT de pedidos pasan sin modificarse tras el traslado (FR-019, SC-008).
- **Alternativas**:
  - `@Bean` en `TractorStoreApplication`: **rechazada por el autor**. Es el paquete raíz, fuera de
    todo módulo, el mismo problema que el hallazgo #1 de la review 006.
  - `Instant.now()` directo en `cart`: no se puede fijar en los tests unitarios del servicio.
  - `@Primary` en el bean de `order`: mantiene el acoplamiento oculto.

## R10. Cookie de sesión en las cuatro rutas (FR-002)

- **Decisión**: igual que `OrderController`. Cada handler llama a
  `sessionCookies.resolveOrIssue(request, response)` **antes** del caso de uso, así que un 200, 404,
  409, 500 o el 400 de límites (que nace en el dominio) llevan `Set-Cookie` cuando faltaba. Un **400 de Bean Validation o de cuerpo ilegible no
  lo lleva**, porque Spring rechaza la petición antes de entrar en el controller (cuerpo con `@Valid`,
  o `{sku}` con validación de método).
- **Razón**: reutiliza el componente compartido sin cambiar sus atributos y mantiene la misma
  semántica que `POST /orders` (`contracts/orders-api.md` de la 004). El front no llama a estas
  rutas, así que un 400 sin cookie no le afecta.
- **Alternativas**: un `HandlerInterceptor` o filtro que emita la cookie en toda la ruta
  `/api/v1/cart/**` (cubriría los 400, pero añade un componente técnico nuevo que el principio II
  no recoge en `shared`).
- **Spec corregida** (aceptado por el autor el 2026-12-04): FR-002 y el Edge Case de la cookie
  inválida dicen ya que los 400 de validación o de cuerpo ilegible no fijan la cookie, como en
  `POST /orders`. [contracts/cart-api.md](contracts/cart-api.md) recoge lo mismo.

## R11. Totales sin depender de `order` (FR-004)

- **Decisión**: `cart.domain.model.CartAmounts` calcula `subTotal = Σ precio × cantidad`,
  `tax = subTotal × 0,21` con `setScale(2, HALF_UP)` y `total = subTotal + tax`, todo en
  `BigDecimal` de escala 2. Test parametrizado con los mismos casos que `VatTest` de `order`,
  incluido subtotal 0,05 → IVA 0,01 (SC-002).
- **Razón**: FR-004 prohíbe depender de `order`. `Money`/`Vat` son dominio de `order` y no caben en
  `shared`, que no admite lógica de negocio. La duplicación es de unas pocas líneas y está por
  debajo del umbral de Sonar (≤ 3 % de código nuevo duplicado).
- **Alternativas**: mover `Money`/`Vat` a `shared` (lógica de negocio en `shared`, haría falta ADR
  y enmienda); exponerlos en `order.api` (crea la dependencia `cart → order`).

## R12. Mini-cart y líneas huérfanas

- **Decisión**: `GET /cart/mini` llama a `GetCartUseCase` y devuelve su `totalItems`, sin caso de
  uso propio. `CartPricing` omite las líneas cuyo SKU ya no devuelve `catalog.findVariants`: ni se
  muestran ni cuentan en los totales, y no se borran (Edge Case).
- **Razón**: FR-018 exige el **mismo** valor que el carrito completo. Calcularlo con la misma ruta
  de código lo garantiza, aunque cueste una consulta al catálogo (despreciable). YAGNI frente a un
  `GetMiniCartUseCase` con un `SUM(quantity)` que contaría las huérfanas.
- **Alternativas**: `SELECT SUM(quantity)` (más rápido, pero contaría líneas huérfanas y se
  desviaría de `totalItems` en ese caso teórico).
