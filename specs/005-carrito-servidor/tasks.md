---

description: "Lista de tareas de 005 carrito en servidor"
---

# Tasks: Carrito en servidor (cierra en el backend la desviación de la ADR 0011)

**Input**: Documentos de diseño de `specs/005-carrito-servidor/`

**Prerequisites**: plan.md, spec.md (D1–D10, Clarifications 2026-12-04), research.md (R1–R12),
data-model.md, contracts/ (cart-api.md, module-apis.md), quickstart.md

**Tests**: SÍ. La constitución III exige un test en rojo antes de cada código de producción, y la
spec pide tests automáticos explícitos (SC-003 regresión .NET, SC-005 concurrencia, SC-008 pedidos
sin modificar). En cada historia los tests van primero y **deben fallar** (o no compilar) antes de
su implementación. La regresión .NET "quitar un SKU vaciaba el carrito" lleva
`@DisplayName("regresión: …")` en `CartTest` y en `CartApiIT`.

**Organization**: por historia de usuario (P1 → P3). Antes va la fase de gobierno (FR-026), que
bloquea el código: la enmienda 1.5.0 de la constitución y la Actualización 2026-12-04 de la ADR 0011
(plan, Constitution Check: "ninguna tarea de código puede ir antes").

## Format: `[ID] [P?] [Story] Description`

- **[P]**: se puede hacer en paralelo (ficheros distintos, sin dependencias pendientes)
- **[Story]**: historia a la que pertenece (US1, US2, US3)
- Rutas relativas a la raíz del repo. Paquete raíz `com.tractorstore`:
  - `main/` = `src/main/java/com/tractorstore/`
  - `test/` = `src/test/java/com/tractorstore/`
  - `res/` = `src/main/resources/`
- Puerto local de PostgreSQL en el equipo del autor: `DB_PORT=55432` (el 5432 lo ocupa un
  PostgreSQL nativo).
- Código, nombres y comentarios en inglés; documentación en español. Antes de escribir tests o
  configuración, cargar las skills `spring-boot-4-notes`, `testing-strategy`,
  `hexagonal-architecture` y `modular-architecture`.

---

## Phase 1: Setup y gobierno (bloquea todo el código)

**Purpose**: registrar el cambio de principio, la nueva dependencia entre módulos y el contrato
ampliado **antes** de tocar código (FR-026; CLAUDE.md: "Cambios de principio o de arquitectura →
`/adr` antes de tocar código"), y fijar la línea base.

- [X] T001 Enmendar `.specify/memory/constitution.md` de 1.4.1 a **1.5.0** (MINOR, D2): (a) principio VI: sustituir "el carrito no está en servidor" por "carrito en servidor en el backend, ligado a `ts_session`; el front sigue con `localStorage` hasta su issue #1"; (b) principio II: añadir a la lista cerrada de `shared` "el reloj único de la aplicación (`ClockConfiguration`, research R9 de la 005\*)"; (c) línea de versión con `Last Amended: 2026-12-04`; (d) *Sync Impact Report* 1.5.0 al principio con los principios tocados y los ficheros dependientes (ADR 0011, `docs/api-contract.md`, `docs/requisitos.md`, `docs/backlog.md`, skills). **Parar y esperar la aprobación del autor** antes de seguir con T002
- [X] T002 Añadir a `docs/adr/0011-contrato-carrito-y-pedidos-segun-front.md` la sección "## Actualización 2026-12-04" (FR-026) con: las 4 rutas (`GET /cart`, `GET /cart/mini` → `{ totalItems }`, `POST /cart/items`, `DELETE /cart/items/{sku}`, D5 y D8); la dependencia nueva `cart → catalog :: api, inventory :: api, shared`; la operación de solo lectura `InventoryApi.availableUnits` (D3); `ErrorKind.INVALID` + `InvalidRequestException` como ampliación de la jerarquía de errores de `shared` (research R7); el traslado del bean `Clock` a `shared.infrastructure.config.ClockConfiguration` (R9); la deuda del vaciado al confirmar ligada al `CartService` del front (D4); la referencia a la constitución 1.5.0. Corregir en la misma ADR el texto que dice que la 005\* "cambia el front", con fecha 2026-12-01 (depende de T001)
- [X] T003 [P] Reescribir la sección Cart de `docs/api-contract.md` copiando `specs/005-carrito-servidor/contracts/cart-api.md` (modelos `Cart`, `CartItem`, `MiniCart`, `AddItemBody`; reglas de cookie con la excepción de los 400 de validación; las 4 rutas con su tabla de comprobaciones en orden; límites D9: 50 líneas y 99 unidades → 400 `VALIDATION_ERROR`). Quitar que `GET /cart` es "siempre vacío" y reescribir la limitación conocida: el front sigue con `localStorage` y precio "desde" (`AU-07-YE` 4000 en el carrito del front, 5000 en el recibo) hasta la issue del front #1. Actualizar `.claude/skills/api-contract/SKILL.md` si resume la sección Cart (depende de T002)
- [X] T004 [P] Actualizar `docs/requisitos.md`: funcional 4 "cerrado en backend (005\*), pendiente en front (issue del front #1)"; funcional 6 "vaciado al confirmar pendiente (D4), ligado al `CartService` del front"; fila *Módulo Cart* con las 4 rutas, precio y stock como autoridad del backend; fila de desviación de la ADR 0011 actualizada a "cerrada en backend el 2026-12-04" (depende de T002)
- [X] T005 [P] Actualizar `docs/backlog.md`: fila 005\* corregida según D1 (`POST /orders` no cambia, no lee ni vacía el carrito del servidor), con fecha **2026-12-08** y estado "en curso"; en la fila 010 añadir dos pendientes con fecha **2026-12-15**: "purga de carritos abandonados" (D10) y la deuda "vaciar el carrito al confirmar" (D4), esta **condicionada al `CartService` del front** ([issue del front #1](https://github.com/JesusJs/the-tractore-store/issues/1)): no se hace hasta que el front consuma los endpoints del carrito. Ninguna fila contradice este `tasks.md` (depende de T002)
- [X] T006 [P] Actualizar `.claude/skills/modular-architecture/SKILL.md` (tabla de dependencias: `cart → catalog :: api, inventory :: api, shared`; `shared` con `ClockConfiguration`) y revisar `CLAUDE.md` (resumen de `shared`): si enumera las piezas de `shared`, añadir el reloj (depende de T001, T002)
- [X] T007 Verificar la línea base: `DB_PORT=55432 docker compose up -d --wait postgres` y `./mvnw verify` en verde en la rama `005-carrito-servidor` antes de tocar código. Anotar cualquier fallo previo en la descripción del PR; no se arregla aquí

**Checkpoint**: constitución 1.5.0 aprobada, ADR 0011 actualizada, contrato, requisitos, backlog y
skills al día; línea base verde.

---

## Phase 2: Foundational (prerrequisitos de todas las historias)

**Purpose**: piezas compartidas por las tres historias: el reloj en `shared`, la dependencia
declarada de `cart` y la ayuda de datos de los IT (con el seed de stock en un helper común). La
migración `V7` va en US1, después de su test en rojo (constitución III).

**⚠️ CRITICAL**: ninguna historia empieza hasta cerrar esta fase.

- [X] T008 Trasladar el bean `Clock` a `shared` (R9): crear `main/shared/infrastructure/config/ClockConfiguration.java` (`@Configuration(proxyBeanMethods = false)`, clase package-private, `@Bean Clock clock()` → `Clock.systemUTC()`; Javadoc en inglés: "single UTC clock of the application; use cases receive it by constructor and domains only see `Instant`") y **borrar** `main/order/infrastructure/config/OrderClockConfiguration.java`. Añadir `ClockConfiguration` a la enumeración del Javadoc de `main/shared/package-info.java`. Es una refactorización cubierta por tests existentes: `./mvnw verify` con `OrderPlacedEventIT`, `OrderApiIT`, `OrderConcurrencyIT`, `OrderPlacedRollbackIT` y `PlaceOrderServiceTest` en verde **sin modificarlos** (FR-019, SC-008)
- [X] T009 [P] Cambiar `main/cart/package-info.java` a `allowedDependencies = {"catalog :: api", "inventory :: api", "shared"}` (FR-022, contracts/module-apis.md) y su Javadoc ("Cart module: one cart per anonymous session; reads prices from the catalog and stock from the inventory"). `./mvnw test -Dtest=ModularityTests` en verde
- [X] T010 [P] Crear el helper de test común `src/test/java/testsupport/StockSeed.java` (paquete `testsupport`, **fuera de `com.tractorstore`**, como `src/test/java/archfixtures` de la 002, para que ni Modulith ni ArchUnit lo traten como parte de un módulo; `public final class`, constructor privado, comentario en inglés) con `public static String insert()`, que devuelve el `INSERT INTO inventory_stock … ;` extraído de `res/db/migration/V4__inventory_stock.sql` con la misma regex que hoy usa `OrderTestData` (`(?s)INSERT INTO inventory_stock.*?;`) y la misma `IllegalStateException` si no lo encuentra. Rojo primero: `src/test/java/testsupport/StockSeedTest.java` comprueba que `insert()` empieza por `INSERT INTO inventory_stock`, termina en `;` y contiene `'CL-01-GY'`. Después `test/order/OrderTestData.java` borra su `stockSeedInsert()` y usa `StockSeed.insert()` en `restoreSeed`; ninguna clase `*Test`/`*IT` de pedidos cambia (FR-019). Comprobar igualmente `./mvnw test -Dtest=ModularityTests` en verde (`detectsTheFiveBusinessModulesPlusShared` sigue con los seis módulos). `./mvnw verify` con los IT de pedidos en verde
- [X] T011 Crear `test/cart/CartTestData.java` (`final class`, package-private, mismo estilo que `test/order/OrderTestData.java`): `clean(JdbcTemplate)` borra, en este orden, `event_publication`, `order_line`, `order_order`, `cart_line`, `cart_cart` e `inventory_stock`, y restaura el stock con `StockSeed.insert()` (los IT del carrito crean pedidos en T037 y una publicación pendiente estropearía otro IT al arrancar, review C10); `seedLine(jdbc, UUID session, String sku, int quantity, Instant addedAt)` inserta `cart_cart` con `ON CONFLICT DO NOTHING` y la línea; `setStock(jdbc, sku, units)`; `lines(jdbc, UUID session)` devuelve `sku`/`quantity` ordenados por `added_at, sku` para comprobar que un error no cambió nada (SC-004); `deleteStock(jdbc, sku)` borra la fila de stock de un SKU (depende de T010)

**Checkpoint**: reloj único en `shared` con los IT de pedidos verdes, seed de stock en el
paquete de test `testsupport` (fuera de `com.tractorstore`), `cart` declara sus dependencias y Modulith verifica sin ciclos.

---

## Phase 3: User Story 1 - Ver el carrito de mi sesión (Priority: P1) 🎯 MVP

**Goal**: `GET /api/v1/cart` devuelve el carrito guardado para la cookie `ts_session`, con precio
real del catálogo leído en el momento, totales con IVA 21 % `HALF_UP` y orden de primer añadido; la
cookie se sigue fijando para el front actual.

**Independent Test**: quickstart §3 (sin cookie → vacío + cookie; cookie inválida → cookie nueva) y
`CartApiIT` con la BD sembrada por `CartTestData` (`CL-01-GR` × 2, `AU-07-YE` × 1 → precio 5000,
`totalItems` 3, totales a mano); con el front sin cambios, recorrido ficha → carrito → checkout →
gracias (quickstart §7).

> Nota de compilación: `Cart` deja de ser el `record` vacío actual. Entre T021 y T028 el módulo no
> compila; hacer T021–T028 seguidos y confirmar el verde en T029.

### Tests for User Story 1 (rojo primero) ⚠️

- [X] T012 [P] [US1] Crear `test/cart/domain/model/CartLineTest.java`: rechaza (`IllegalArgumentException`/`NullPointerException`) `sku` nulo, vacío o de más de 20 caracteres, `quantity` < 1 o > 99 y `addedAt` nulo; trunca `addedAt` a microsegundos (`Instant` con nanos → `truncatedTo(MICROS)`, R4); `increment()` devuelve `quantity + 1` con el mismo `sku` y `addedAt`
- [X] T013 [P] [US1] Reescribir `test/cart/domain/model/CartTest.java` (parte de lectura): `Cart.empty(session)` sin líneas y `totalItems()` 0; `Cart.restore(session, lines)` conserva el orden recibido; `lines()` es inmutable (`UnsupportedOperationException`); `totalItems()` = Σ cantidades; `restore` rechaza SKU duplicado, más de `MAX_LINES` (50) líneas y `sessionId` nulo; constantes `MAX_LINES = 50` y `MAX_QUANTITY = 99`
- [X] T014 [P] [US1] Crear `test/cart/domain/model/CartAmountsTest.java`, `@ParameterizedTest` con los mismos casos que `test/order/domain/model/VatTest.java` (incluido subtotal 0,05 → IVA 0,01, SC-002): `subTotal = Σ unitPrice × quantity`, `tax = subTotal × 0.21` con `setScale(2, RoundingMode.HALF_UP)`, `total = subTotal + tax`, todos con escala 2; lista vacía → `0.00 / 0.00 / 0.00`
- [X] T015 [P] [US1] Crear `test/cart/application/service/CartPricingTest.java` (Mockito, `CatalogApi` simulado): **una sola** llamada a `findVariants` con todos los SKUs del carrito (verificar `times(1)`) y ninguna con carrito vacío; cada `CartView.Item` con `productId`, `sku`, `productName`, `variantName`, `price` e `image` del catálogo (`AU-07-YE` → 5000) y la `quantity` del carrito; mantiene el orden del carrito aunque el catálogo devuelva otro; omite las líneas cuyo SKU no vuelve (ni en `items` ni en `totalItems` ni en importes, R12); importes vía `CartAmounts`
- [X] T016 [P] [US1] Reescribir `test/cart/application/service/GetCartServiceTest.java`: sin carrito guardado (`findBySession` → `Optional.empty()`) devuelve la vista de `Cart.empty(session)`; con carrito, delega en `CartPricing`; nunca llama a métodos de escritura ni de bloqueo del repositorio
- [X] T017 [P] [US1] Crear `test/cart/infrastructure/persistence/adapter/CartPersistenceIT.java` con el mismo montaje que `test/order/infrastructure/persistence/adapter/OrderPersistenceIT.java` (`@DataJpaTest` + Testcontainers `postgres:17.12`, Flyway real): `findBySession` de una sesión sin fila → vacío; con líneas sembradas por SQL en desorden → devueltas por `added_at` y, a igual `added_at`, por `sku` (R4); otra sesión no ve esas líneas (FR-006)
- [X] T018 [P] [US1] Reescribir `test/cart/infrastructure/web/controller/CartControllerTest.java` para `GET /api/v1/cart` (`@WebMvcTest` + `@MockitoBean GetCartUseCase`, `SessionCookies` real como hoy): sin cookie y con cookie no UUID → `Set-Cookie: ts_session=…; Path=/; HttpOnly; SameSite=Lax` y el caso de uso recibe el UUID **nuevo**, nunca el valor recibido; con cookie válida → sin `Set-Cookie` y el caso de uso recibe ese UUID; JSON con la forma exacta `{ items[{productId, variantId, productName, variantName, price, quantity, image}], totalItems, subTotal, tax, total }` y `variantId` = SKU; vacío → `{"items":[],"totalItems":0,"subTotal":0,"tax":0,"total":0}`
- [X] T019 [P] [US1] Ampliar `test/cart/CartApiIT.java` (`@SpringBootTest(RANDOM_PORT)` + `RestTestClient`, `CartTestData.clean` en `@AfterEach`) con los escenarios 1–4 de P1: sin cookie → 200 vacío + cookie nueva; cookie inválida → cookie nueva y vacío; sesión sembrada con `CL-01-GR` × 2 (primero) y `AU-07-YE` × 1 → orden de primer añadido, `AU-07-YE` a 5000, `totalItems` 3 y `subTotal`/`tax`/`total` calculados a mano en el test; otra cookie ve su carrito vacío (SC-006)

### Implementation for User Story 1

- [X] T020 [US1] Crear `res/db/migration/V7__cart_schema.sql` (FR-021, data-model §4) con `CartPersistenceIT` (T017) ya en rojo (constitución III): comentario en inglés al principio, `CREATE TABLE cart_cart (session_id UUID PRIMARY KEY);` y `CREATE TABLE cart_line (session_id UUID NOT NULL REFERENCES cart_cart (session_id), sku VARCHAR(20) NOT NULL, quantity INTEGER NOT NULL CHECK (quantity BETWEEN 1 AND 99), added_at TIMESTAMP WITH TIME ZONE NOT NULL, PRIMARY KEY (session_id, sku));`. Sin FKs a tablas de otros módulos, sin índice extra, sin dataset. `V1`–`V6` no se tocan
- [X] T021 [P] [US1] Crear `main/cart/domain/model/CartLine.java`: `record CartLine(String sku, int quantity, Instant addedAt)` con constructor compacto que valida "`sku` no vacío, ≤ 20", "`quantity` 1–99" y "`addedAt` no nulo", y trunca `addedAt` a `ChronoUnit.MICROS` (R4); método `CartLine increment()` (`quantity + 1`, mismo `addedAt`). Java puro
- [X] T022 [US1] Reescribir `main/cart/domain/model/Cart.java` como clase (no `record`) agregado: campos `UUID sessionId` y `List<CartLine> lines` en orden de primer añadido; `public static final int MAX_LINES = 50`, `MAX_QUANTITY = 99`; `static Cart empty(UUID)`, `static Cart restore(UUID, List<CartLine>)` (valida sin duplicados de SKU y ≤ 50 líneas), `UUID sessionId()`, `List<CartLine> lines()` (copia inmutable), `int totalItems()`. Javadoc en inglés sin la mención "always empty". Java puro (depende de T021)
- [X] T023 [P] [US1] Crear `main/cart/domain/model/CartAmounts.java`: `record CartAmounts(BigDecimal subTotal, BigDecimal tax, BigDecimal total)` con `record PricedQuantity(BigDecimal unitPrice, int quantity)` anidado y `static CartAmounts of(List<PricedQuantity>)` según FR-004 (tasa 0.21 como constante privada, `HALF_UP`, escala 2). Comentario en inglés: "same rule as the order receipt (ADR 0011); duplicated on purpose so cart does not depend on order (research R11)"
- [X] T024 [P] [US1] Crear `main/cart/application/model/CartView.java`: `record CartView(List<Item> items, int totalItems, BigDecimal subTotal, BigDecimal tax, BigDecimal total)` con `record Item(String productId, String sku, String productName, String variantName, BigDecimal price, int quantity, String image)` anidado (data-model §2)
- [X] T025 [US1] Crear `main/cart/domain/port/out/CartRepository.java` con `Optional<Cart> findBySession(UUID sessionId)` (lectura, sin bloqueo). Los métodos de escritura llegan en US2 (T043) (depende de T022)
- [X] T026 [US1] Crear la persistencia (data-model §3, R3): `main/cart/infrastructure/persistence/entity/CartEntity.java` (`@Entity @Table(name = "cart_cart")`, `@Id UUID sessionId`, `@ElementCollection @CollectionTable(name = "cart_line", joinColumns = @JoinColumn(name = "session_id")) List<CartLineEmbeddable> lines`, sin `@OrderColumn`), `main/cart/infrastructure/persistence/entity/CartLineEmbeddable.java` (`@Embeddable`: `sku`, `quantity`, `addedAt` → `added_at`), `main/cart/infrastructure/persistence/repository/JpaCartRepository.java` (`JpaRepository<CartEntity, UUID>`) y `main/cart/infrastructure/persistence/adapter/CartRepositoryAdapter.java` (implementa `findBySession`; ordena por `addedAt` y desempata por `sku`; mapea a `Cart.restore`). Los `package-info.java` existentes de `persistence` se conservan (depende de T020, T025)
- [X] T027 [US1] Crear `main/cart/application/service/CartPricing.java` (`@Service`, package-private, sin `@Transactional` propio): `CartView price(Cart cart)` con una única llamada a `CatalogApi.findVariants(skus)` (ninguna si el carrito está vacío), omite líneas huérfanas, conserva el orden del carrito y calcula `CartAmounts` (R12, FR-003, FR-004) (depende de T022–T024)
- [X] T028 [US1] Cambiar `main/cart/application/port/in/GetCartUseCase.java` a `CartView get(UUID sessionId)` y reescribir `main/cart/application/service/GetCartService.java` (`@Transactional(readOnly = true)`): `findBySession(session).orElseGet(() -> Cart.empty(session))` → `CartPricing.price`. Crear `main/cart/infrastructure/web/mapper/CartDtoMapper.java` (`CartView` → `CartResponse`, `Item.sku` → `variantId`) y actualizar `main/cart/infrastructure/web/controller/CartController.java`: `UUID session = sessionCookies.resolveOrIssue(request, response)` antes del caso de uso (R10), respuesta vía mapper, `@Tag` "Anonymous session cart", `@Operation` y `@ApiResponse` sin "always empty". Quitar de `main/cart/infrastructure/web/dto/CartItemResponse.java` el Javadoc "Never sent" (depende de T025–T027)
- [X] T029 [US1] `./mvnw test` y `./mvnw verify -Dit.test='Cart*IT'` en verde (T012–T019); comprobar quickstart §3 a mano y quickstart §7 con el front sin cambios (SC-001, FR-020): sin errores de red ni de consola y `ts_session` tras abrir el carrito. *Verificado 2026-12-07: `./mvnw verify` verde (458 unit + 180 IT); §3 y §7 con el front real sobre la app y un Postgres desechable (ficha → añadir → checkout → gracias, `POST /orders` 201, sin errores de red; la consola solo mostró dos `NG04002` por abrir rutas profundas a mano, ajenos al flujo).*

**Checkpoint**: P1 entregable: `GET /cart` lee el carrito guardado con precio real; el front sigue
funcionando igual.

---

## Phase 4: User Story 2 - Añadir y quitar variantes (Priority: P2)

**Goal**: `POST /api/v1/cart/items` suma una unidad comprobando, en orden, formato → validación →
catálogo → límites → stock, de forma atómica por sesión; `DELETE /api/v1/cart/items/{sku}` quita
solo esa línea (regresión .NET), idempotente. Ningún error modifica el carrito.

**Independent Test**: quickstart §4–§5 con una cookie (dos `CL-01-GR`, un `AU-07-YE`, quitar
`CL-01-GR` → queda `AU-07-YE` × 1) y `CartApiIT` + `CartConcurrencyIT` para límites, errores y
concurrencia.

### Tests for User Story 2 (rojo primero) ⚠️

- [X] T030 [P] [US2] Ampliar `test/cart/domain/model/CartTest.java` con `add(sku, availableUnits, now)` y `remove(sku)` (FR-014): SKU nuevo → línea al final con cantidad 1 y `addedAt = now`; SKU presente → `quantity + 1` sin cambiar posición ni `addedAt` (FR-005); SKU nuevo con 50 líneas → `CartLimitExceededException` y el carrito igual; SKU presente con 50 líneas, stock y < 99 → se acepta (escenario 6); línea con 99 → `CartLimitExceededException`; `quantity actual + 1 > availableUnits` → `OutOfStockException` (incluido `availableUnits = 0` y stock 2 con 2 en el carrito); límites y stock a la vez → gana el límite (FR-013); `remove` de un SKU con varias líneas deja las demás intactas con `@DisplayName("regresión: quitar un SKU no vacía el resto del carrito")` (SC-003); `remove` de un SKU ausente no cambia nada (D7); `remove` del último → vacío
- [X] T031 [P] [US2] Ampliar `test/shared/infrastructure/web/GlobalExceptionHandlerTest.java`: una subclase de prueba de `InvalidRequestException` con `code = "VALIDATION_ERROR"` → 400, cuerpo `{ code, message, traceId }` sin `details` y cabecera `X-Trace-Id`
- [X] T032 [P] [US2] Ampliar `test/inventory/application/service/GetStockServiceTest.java` y `test/inventory/application/service/InventoryApiAdapterTest.java` con `availableUnits`: SKU con fila → sus unidades; sin fila → `0` sin excepción (R5, R6); el adaptador delega en `GetStockUseCase.availableUnits` y `decreaseStock` sigue igual
- [X] T033 [P] [US2] Crear `test/cart/application/service/AddCartItemServiceTest.java` (Mockito, `Clock.fixed`): orden de los colaboradores simulados `catalog.findVariants([sku])` → `lockOrCreate(session)` → `inventory.availableUnits(sku)` → `save` → `CartPricing.price` (`InOrder`, R8); el efecto de `Cart.add` se comprueba por el estado del carrito capturado en `save` (`ArgumentCaptor`), porque `Cart` es un objeto real y no un mock; SKU desconocido → `VariantNotFoundException` sin llamar a `lockOrCreate`, `availableUnits` ni `save`; límite o stock → la excepción se propaga y `save` no se llama; `addedAt` de una línea nueva = `Instant` del reloj fijo
- [X] T034 [P] [US2] Crear `test/cart/application/service/RemoveCartItemServiceTest.java`: con carrito (`lock` → presente) → `remove` + `save` + pintado; sin carrito (`lock` → vacío) → vista de `Cart.empty(session)` sin `save` ni `lockOrCreate` (no crea fila); no llama al catálogo para validar el SKU (D7)
- [X] T035 [P] [US2] Ampliar `test/cart/infrastructure/persistence/adapter/CartPersistenceIT.java`: `lockOrCreate` crea la fila `cart_cart` si falta y devuelve el carrito vacío; con fila existente devuelve sus líneas; `lock` sin fila → vacío y no crea nada; `save` reemplaza las líneas conservando `added_at` y respetando la PK `(session_id, sku)` al borrar y reinsertar en la misma transacción (riesgo de R3); un `INSERT` por SQL directo en `cart_line` con `quantity` 0 y otro con `quantity` 100 fallan por el `CHECK (quantity BETWEEN 1 AND 99)` (FR-021)
- [X] T036 [P] [US2] Ampliar `test/cart/infrastructure/web/controller/CartControllerTest.java` con `@MockitoBean AddCartItemUseCase` y `RemoveCartItemUseCase`: `POST` válido → 200 `Cart`; campos extra (`quantity`, `price`) ignorados (el caso de uso recibe solo el SKU); `sku` ausente, `""`, 21 caracteres y `"<script>"` → 400 `VALIDATION_ERROR` con `details.sku` sin el valor recibido y **sin** `Set-Cookie` (FR-002); `{"sku":123}`, `{"sku":1.5}`, `{"sku":true}` y `{` → 400 `MALFORMED_REQUEST` sin `Set-Cookie`; el caso de uso lanzando `VariantNotFoundException` → 404, `OutOfStockException` → 409, `CartLimitExceededException` → 400 `VALIDATION_ERROR` sin `details`, los tres **con** `Set-Cookie` cuando falta la cookie; `DELETE /items/CL-01-GR` → 200; `DELETE` con `{sku}` de 21 caracteres o con caracteres no permitidos → 400 `VALIDATION_ERROR`; sin cookie → `Set-Cookie` y el caso de uso recibe el UUID nuevo (escenario 14); el caso de uso lanzando una `RuntimeException` con un mensaje interno (p. ej. `"connection refused to db-host"`) → 500 `INTERNAL_ERROR` **con** `Set-Cookie` cuando falta la cookie y sin el mensaje interno ni la traza en el cuerpo (FR-002, Edge Case "BD caída")
- [X] T037 [P] [US2] Ampliar `test/cart/CartApiIT.java` con los escenarios 1–14 de P2 contra la BD real: suma 1 y 2 sin duplicar línea; `XX-99-ZZ` y `cl-01-gr` → 404; stock 0 (`CartTestData.setStock`) → 409; SKU del catálogo sin fila de stock (`CartTestData.deleteStock`) → 409 `OUT_OF_STOCK` (R5); stock 2 con 2 en el carrito → 409 y la línea sigue con 2; 50 líneas sembradas + SKU nuevo → 400 y añadir uno de los 50 → 200; línea con 99 sembrada → 400 y sigue con 99; tras **cada** error, `CartTestData.lines` es idéntico al de antes (SC-004); `DELETE` del escenario 11 con `@DisplayName("regresión: quitar un SKU no vacía el resto del carrito")`; `DELETE` de un SKU ausente → 200 sin cambios; el último → vacío con totales 0; sin cookie → cookie nueva y la operación actúa en la sesión nueva. Añadir un caso que confirme que `POST /orders` no vacía el carrito del servidor (D1, D4)
- [X] T038 [P] [US2] Crear `test/cart/CartConcurrencyIT.java` con el mismo esquema que `test/order/OrderConcurrencyIT.java` (R2): `@RepeatedTest`, dos hilos, latch `ready` y `start`, cada `Future` con `get(…, TimeUnit.SECONDS)`. Caso obligatorio: dos `POST /cart/items` simultáneos del mismo SKU con la misma cookie y stock suficiente → ambos 200 y cantidad **2** (FR-008, SC-005). Caso adicional: 49 líneas sembradas + dos SKUs nuevos a la vez → uno 200 y otro 400, y quedan 50 líneas

### Implementation for User Story 2

- [X] T039 [P] [US2] Ampliar `shared.error` (R7): añadir `INVALID` a `main/shared/error/ErrorKind.java` (Javadoc "Request is invalid for the current state (cart limits); translated to 400"), crear `main/shared/error/InvalidRequestException.java` (abstracta, Java puro, `kind()` → `INVALID`, mismo estilo que `ConflictException`) y mapear `case INVALID -> HttpStatus.BAD_REQUEST` en el `switch` de `main/shared/infrastructure/web/GlobalExceptionHandler.java`, con el `code` de la excepción y sin `details`
- [X] T040 [P] [US2] Añadir la lectura de stock (D3, FR-023, contracts/module-apis.md): `int availableUnits(String sku)` en `main/inventory/api/InventoryApi.java` con el Javadoc exacto del contrato ("Units of `sku` left right now; 0 if the SKU has no stock row. Read only: it never reserves or decreases stock. Joins the caller's transaction if there is one."); `int availableUnits(String sku)` en `main/inventory/application/port/in/GetStockUseCase.java`; implementación en `main/inventory/application/service/GetStockService.java` (`stock.findBySku(sku).map(StockItem::units).orElse(0)`); `main/inventory/application/service/InventoryApiAdapter.java` recibe también `GetStockUseCase` y delega. `decreaseStock` no cambia
- [X] T041 [US2] Crear las excepciones de dominio en `main/cart/domain/exception/`: `VariantNotFoundException(String sku)` (extiende `NotFoundException`, `code = "VARIANT_NOT_FOUND"`, mensaje con el SKU), `OutOfStockException(String sku)` (extiende `ConflictException`, `code = "OUT_OF_STOCK"`, mensaje con el SKU) y `CartLimitExceededException` (extiende `InvalidRequestException`, `code = "VALIDATION_ERROR"`, factorías `lines()` → "Cart line limit reached" y `quantity()` → "Line quantity limit reached"; nunca refleja el SKU) (depende de T039)
- [X] T042 [US2] Añadir a `main/cart/domain/model/Cart.java` `void add(String sku, int availableUnits, Instant now)` y `void remove(String sku)` según data-model §1: primero límites ("SKU nuevo con `MAX_LINES` líneas" o "línea con `MAX_QUANTITY`" → `CartLimitExceededException`), después stock (`quantity actual + 1 > availableUnits` → `OutOfStockException`); solo si todo pasa, `increment()` en su posición o `new CartLine(sku, 1, now)` al final; `remove` filtra solo ese SKU y no hace nada si no está (depende de T041)
- [X] T043 [US2] Ampliar el puerto y el adaptador (R2, R3): en `main/cart/domain/port/out/CartRepository.java` añadir `Cart lockOrCreate(UUID sessionId)`, `Optional<Cart> lock(UUID sessionId)` y `void save(Cart cart)` (Javadoc: "lock methods require the caller's transaction"); en `main/cart/infrastructure/persistence/repository/JpaCartRepository.java` añadir `@Modifying @Query(value = "INSERT INTO cart_cart (session_id) VALUES (:sessionId) ON CONFLICT DO NOTHING", nativeQuery = true) void insertIfAbsent(UUID sessionId)` y `@Lock(LockModeType.PESSIMISTIC_WRITE) Optional<CartEntity> findLockedBySessionId(UUID sessionId)`; implementarlos en `main/cart/infrastructure/persistence/adapter/CartRepositoryAdapter.java` (`lockOrCreate` = `insertIfAbsent` + `findLockedBySessionId`; `save` reemplaza la colección de la entidad bloqueada) (depende de T042)
- [X] T044 [US2] Crear `main/cart/application/port/in/AddCartItemUseCase.java` (`CartView add(UUID sessionId, String sku)`) y `main/cart/application/service/AddCartItemService.java` (`@Service @Transactional`, package-private; recibe `CatalogApi`, `InventoryApi`, `CartRepository`, `CartPricing` y `Clock` por constructor, sin `@Qualifier`) con el orden de R8: `findVariants(List.of(sku))` vacío → `VariantNotFoundException`; `lockOrCreate`; `availableUnits`; `cart.add(sku, available, clock.instant())`; `save`; `CartPricing.price` (depende de T040, T043)
- [X] T045 [P] [US2] Crear `main/cart/application/port/in/RemoveCartItemUseCase.java` (`CartView remove(UUID sessionId, String sku)`) y `main/cart/application/service/RemoveCartItemService.java` (`@Service @Transactional`): `lock(session)`; si existe, `remove` + `save` + `price`; si no, `price(Cart.empty(session))` sin escribir (data-model §2) (depende de T043)
- [X] T046 [US2] Crear `main/cart/infrastructure/web/dto/AddCartItemRequest.java` (`@JsonIgnoreProperties(ignoreUnknown = true)` de `com.fasterxml.jackson.annotation`; `record AddCartItemRequest(@NotBlank @Size(max = 20) @Pattern(regexp = InputPatterns.CATALOG_ID, message = InputPatterns.CATALOG_ID_MESSAGE) String sku)`); añadir `ITEMS = "/items"` a `main/cart/infrastructure/web/controller/CartPaths.java`; en `CartController` añadir `POST /items` (`@Valid @RequestBody`) y `DELETE /items/{sku}` con las restricciones en el propio parámetro (`@PathVariable @Size(max = 20) @Pattern(regexp = InputPatterns.CATALOG_ID, message = InputPatterns.CATALOG_ID_MESSAGE) String sku`), **sin `@Validated` en la clase**, como `CatalogController`: la validación integrada de Spring MVC lanza `HandlerMethodValidationException`, que `GlobalExceptionHandler` ya traduce a 400 `VALIDATION_ERROR`; con `@Validated` saltaría la validación AOP con `ConstraintViolationException`, que no tiene handler (500). Actualizar el Javadoc de la clase con esa nota, ambos con `resolveOrIssue` antes del caso de uso y 200 con el `Cart` vía `CartDtoMapper`; `@Operation` y `@ApiResponse` 200/400/404/409/413/500 para `POST` y 200/400/500 para `DELETE`, con la nota de cookie de FR-002 (depende de T044, T045)
- [X] T047 [US2] `./mvnw test` y `./mvnw verify` en verde (T030–T038); recorrer quickstart §4–§5 a mano (tabla de errores incluida, comprobando con `GET /cart` que cada error deja el carrito igual) *Verificado 2026-12-07: §4–§5 con curl contra BD vacía; cada error deja el carrito igual.*

**Checkpoint**: P1 + P2: añadir y quitar con reglas de dominio, atómicos por sesión y con la
regresión .NET cerrada por tests.

---

## Phase 5: User Story 3 - Mini-cart (Priority: P3)

**Goal**: `GET /api/v1/cart/mini` → `{ "totalItems": n }`, el mismo valor que el carrito completo,
y las cuatro rutas documentadas en Swagger UI.

**Independent Test**: quickstart §6 (`{"totalItems":…}` igual que `GET /cart`; sin cookie
`{"totalItems":0}` + `Set-Cookie`) y Swagger UI con la etiqueta *Cart* y las cuatro rutas.

### Tests for User Story 3 (rojo primero) ⚠️

- [X] T048 [P] [US3] Ampliar `test/cart/infrastructure/web/controller/CartControllerTest.java`: `GET /api/v1/cart/mini` → 200 `{"totalItems":3}` con la vista simulada de `GetCartUseCase` (2 + 1); sin cookie → `{"totalItems":0}` y `Set-Cookie`; el JSON solo tiene `totalItems` (D5)
- [X] T049 [P] [US3] Ampliar `test/cart/CartApiIT.java` con los escenarios 1–2 de P3 (`CL-01-GR` × 2 y `CL-02-BL` × 1 → `{"totalItems":3}`, igual que `totalItems` de `GET /cart`; sin cookie → 0 + cookie) y `test/ApplicationIT.java` (helper `apiDocs()`) con un test que compruebe en `/v3/api-docs` las rutas `/api/v1/cart`, `/api/v1/cart/mini`, `/api/v1/cart/items` y `/api/v1/cart/items/{sku}` bajo la etiqueta `Cart`, con `description` y las respuestas de FR-025

### Implementation for User Story 3

- [X] T050 [US3] Crear `main/cart/infrastructure/web/dto/MiniCartResponse.java` (`record MiniCartResponse(int totalItems)`), añadir `MINI = "/mini"` a `CartPaths` y `GET /mini` en `CartController` reutilizando `GetCartUseCase` (sin caso de uso propio, R12), con `resolveOrIssue` antes y `@Operation`/`@ApiResponse` 200/500 (depende de T028)
- [X] T051 [US3] `./mvnw verify` en verde (T048–T049); quickstart §6 a mano y Swagger UI en `http://localhost:5271/swagger-ui.html` con las cuatro rutas, descripción, respuestas y errores (FR-025) *Verificado 2026-12-07: Swagger UI con la etiqueta Cart (4 rutas, descripción y respuestas 200/400/404/409/413/500 según la ruta).*

**Checkpoint**: las tres historias funcionan y están documentadas.

---

## Phase 6: Polish & Cross-Cutting Concerns

**Purpose**: comprobaciones que tocan a todas las historias.

- [X] T052 [P] Comprobar FR-019 / SC-008: `git diff main --stat -- src/test/java/com/tractorstore/order src/main/java/com/tractorstore/order` solo muestra el borrado de `OrderClockConfiguration.java` (T008) y el cambio de `OrderTestData.java` para usar `StockSeed` (T010); ninguna clase `*Test`/`*IT` de pedidos modificada *Verificado 2026-12-07: solo cambian `OrderClockConfiguration.java` (borrado) y `OrderTestData.java`.*
- [X] T053 [P] Comprobar arquitectura: `./mvnw test -Dtest='ModularityTests,HexagonalArchitectureTests'` en verde; `cart.domain` sin imports de Spring, JPA ni Jackson; los controllers solo llaman a `*UseCase`; ninguna entidad JPA en las respuestas (FR-024); `order` no importa nada de `cart` y `cart` no escucha `OrderPlaced` (FR-022, `grep -rn "cart" src/main/java/com/tractorstore/order` vacío) *Verificado 2026-12-07 (`verify` en verde con `ModularityTests` y `HexagonalArchitectureTests`; sin imports de Spring/JPA/Jackson en `cart.domain`; en `order` solo aparece la palabra "cart" en un comentario de `PlaceOrderRequest`).*
- [X] T054 Ejecutar `./mvnw spotless:apply` y `./mvnw verify` completo; comprobar en el informe de JaCoCo la cobertura de las clases nuevas de `cart`, `shared.error` e `inventory` para el Quality Gate de SonarCloud (ADR 0010, ≥ 80 % en código nuevo, duplicación ≤ 3 %: `CartAmounts` frente a `Vat`, R11) *Verificado 2026-12-07: JaCoCo total 98,6 % de instrucciones (`cart` 97,4 %, `shared.error` 100 %, `inventory` 100 %). Duplicación no medida en local: la mide SonarCloud en el PR. Secret scan (gitleaks): no se ejecuta en local; lo ejecuta la CI en el job `build` (Secret scan) sobre todo el historial.*
- [X] T055 Recorrer `specs/005-carrito-servidor/quickstart.md` de §1 a §8 contra una BD vacía con un Postgres desechable (`docker compose -p ts-qs005` con `DB_PORT=55433`) para no borrar la BD local; incluye `\d cart_line` (§2) y el front real (§7). Anotar desviaciones y corregir solo texto desactualizado del quickstart *Verificado 2026-12-07 con `ts-qs005` (puerto 55433, BD recreada vacía). Desviaciones corregidas en el quickstart: importes `0.00`/`5000.00`, `\d cart_line` muestra `quantity >= 1 AND quantity <= 99`, y tras §4 queda `AU-08-WH` × 1 (mini-cart = 2). gitleaks no se instaló en local: lo cubre el job `build` (Secret scan) de la CI sobre todo el historial.*
- [X] T056 Comprobar SC-007 en local: las cuatro rutas < 1 s cada una (`curl -w '%{time_total}'`, 5 repeticiones) y anotar las cifras en este `tasks.md` *Medido 2026-12-07 (5 repeticiones, máx.): GET /cart 0,012 s; GET /cart/mini 0,012 s; POST /cart/items 0,021 s; DELETE /cart/items/{sku} 0,015 s. Todas < 1 s.*
- [X] T057 Pasada de coherencia antes del PR: `docs/api-contract.md`, ADR 0011 y `contracts/cart-api.md` coinciden con lo implementado (códigos, cookie, orden de comprobaciones, límites); cualquier diferencia se muestra al autor y espera su confirmación antes del commit `docs` (CLAUDE.md) *Verificado 2026-12-07: única diferencia, `0` → `0.00` del carrito vacío en `docs/api-contract.md` y `contracts/cart-api.md` (confirmada por el autor); códigos, cookie, orden de comprobaciones y límites coinciden.*

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup y gobierno (Phase 1)**: sin dependencias. T001 espera la aprobación del autor; T002
  depende de T001; T003–T006 dependen de T002 y pueden ir en paralelo; T007 en cualquier momento
  antes de la Phase 2.
- **Foundational (Phase 2)**: depende de la Phase 1. **Bloquea todas las historias**. T009 y T010
  en paralelo; T011 depende de T010; T008 es independiente de ellas pero toca `order`, así que se
  confirma su verde antes de seguir.
- **US1 (Phase 3)**: depende de la Phase 2. Es el MVP.
- **US2 (Phase 4)**: depende de US1 (reutiliza `Cart`, `CartRepository`, `CartPricing`,
  `CartDtoMapper` y el controller). Los tests T030–T038 y las piezas fuera de `cart` (T039, T040)
  pueden empezar en cuanto acabe la Phase 2.
- **US3 (Phase 5)**: depende de US1 (`GetCartUseCase`); no depende de US2 (sus tests siembran por
  SQL). Puede ir en paralelo con US2 si se evita tocar a la vez `CartController`, `CartPaths`,
  `CartControllerTest` y `CartApiIT`, que comparten las dos historias.
- **Polish (Phase 6)**: depende de las historias que se entreguen.

### User Story Dependencies

- **US1 (P1)**: tras Foundational; sin dependencias de otras historias.
- **US2 (P2)**: tras US1; amplía el agregado, el puerto y el controller.
- **US3 (P3)**: tras US1; independiente de US2.

### Within Each User Story

- Tests en rojo primero (constitución III).
- De dentro hacia fuera: dominio → aplicación → persistencia → web (skill `hexagonal-architecture`).
- Checkpoint de verificación (T029, T047, T051) antes de pasar a la siguiente historia.

### Parallel Opportunities

- Phase 1: T003, T004, T005 y T006 tras T002.
- Phase 2: T009 y T010 (T011 tras T010).
- US1: los tests T012–T019 entre sí; T021, T023 y T024 tras T020.
- US2: los tests T030–T038 entre sí; T039 y T040 (T041 tras T039); T045 junto a T044.
- US3: T048 y T049.
- Polish: T052 y T053.

---

## Parallel Example: User Story 1

```bash
# Tests en rojo de US1 a la vez:
Task: "CartLineTest en src/test/java/com/tractorstore/cart/domain/model/CartLineTest.java"
Task: "CartAmountsTest en src/test/java/com/tractorstore/cart/domain/model/CartAmountsTest.java"
Task: "CartPricingTest en src/test/java/com/tractorstore/cart/application/service/CartPricingTest.java"
Task: "CartPersistenceIT en src/test/java/com/tractorstore/cart/infrastructure/persistence/adapter/CartPersistenceIT.java"

# Modelos sin dependencias entre sí:
Task: "CartLine en src/main/java/com/tractorstore/cart/domain/model/CartLine.java"
Task: "CartAmounts en src/main/java/com/tractorstore/cart/domain/model/CartAmounts.java"
Task: "CartView en src/main/java/com/tractorstore/cart/application/model/CartView.java"
```

## Parallel Example: User Story 2

```bash
# Piezas fuera de cart, en paralelo:
Task: "ErrorKind.INVALID + InvalidRequestException + GlobalExceptionHandler en src/main/java/com/tractorstore/shared/"
Task: "InventoryApi.availableUnits en src/main/java/com/tractorstore/inventory/"

# Casos de uso tras el puerto ampliado (T043):
Task: "AddCartItemService en src/main/java/com/tractorstore/cart/application/service/AddCartItemService.java"
Task: "RemoveCartItemService en src/main/java/com/tractorstore/cart/application/service/RemoveCartItemService.java"
```

---

## Implementation Strategy

### MVP First (User Story 1)

1. Phase 1: gobierno (constitución 1.5.0 aprobada, ADR 0011, contrato, requisitos, backlog).
2. Phase 2: reloj en `shared`, dependencias de `cart`, `StockSeed` y `CartTestData`.
3. Phase 3: US1 (tests en rojo, `V7` y código) → **parar y validar** con T029 (incluido el front real).

### Incremental Delivery (cierre el 2026-12-10)

1. Gobierno + Foundational → base lista.
2. US1 → `GET /cart` con precio real (MVP, compatible con el front).
3. US2 → añadir/quitar con reglas, concurrencia y regresión .NET (núcleo de la tabla *Módulo Cart*).
4. US3 → mini-cart y Swagger completo.
5. Polish → quickstart completo, SC-007, cobertura y coherencia de documentos.

### Notes

- [P] = ficheros distintos, sin dependencias pendientes.
- Commits en inglés con conventional commits y sin líneas de atribución; antes de cada commit,
  `git diff --cached --stat` y comprobar que coincide con el mensaje.
- Fuera de alcance (no generar tareas): cambios en el front, cambiar `POST /orders` o vaciar el
  carrito al confirmar (D4, deuda en el backlog), reserva de stock, `PUT`/`PATCH` de cantidad,
  purga de carritos abandonados (fila 010, 2026-12-15), login y fusión de carritos.
