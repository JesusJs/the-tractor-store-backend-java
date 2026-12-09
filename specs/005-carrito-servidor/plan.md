# Implementation Plan: Carrito en servidor (cierra en el backend la desviación de la ADR 0011)

**Branch**: `005-carrito-servidor` | **Date**: 2026-12-04 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/005-carrito-servidor/spec.md` (aprobada el
2026-12-04, decisiones D1–D10). Constitution Check contra la v1.4.1, que esta misma spec enmienda a
la 1.5.0 antes del código (FR-026).

## Summary

El módulo `cart` pasa de devolver siempre un carrito vacío a guardar un carrito por sesión
(`ts_session`) en dos tablas propias (`cart_cart`, `cart_line`, migración `V7`). Expone las cuatro
rutas de la guía:

- **P1** `GET /api/v1/cart`: lee las líneas de la sesión (solo SKU, cantidad y momento del primer
  añadido) y las completa en el momento de leer con **una** llamada a `catalog.api.findVariants`
  (precio real, nombres, imagen). Subtotal, IVA 21 % `HALF_UP` y total los calcula el dominio del
  carrito, sin depender de `order`.
- **P2** `POST /api/v1/cart/items` y `DELETE /api/v1/cart/items/{sku}`: una transacción por
  operación que **bloquea la fila `cart_cart` de la sesión** (`INSERT … ON CONFLICT DO NOTHING` +
  `SELECT … FOR NO KEY UPDATE`). Así los añadidos simultáneos de una misma sesión se serializan y las
  reglas de suma, límites (50 líneas / 99 unidades) y stock viven en el agregado `Cart`, Java puro
  (FR-014). El stock se lee con una operación nueva **de solo lectura** de `inventory.api`
  (`availableUnits`, D3). El descuento existente no cambia.
- **P3** `GET /api/v1/cart/mini`: `{ totalItems }`, el mismo valor que el carrito completo.

`order` no cambia (D1, D4). La única dependencia nueva es `cart → catalog :: api, inventory :: api`,
sin ciclos. La documentación (constitución 1.5.0, ADR 0011, contrato, requisitos, backlog y skills)
se actualiza antes del código. Decisiones en [research.md](research.md) (R1–R12).

## Technical Context

**Language/Version**: Java 21 (Temurin)

**Primary Dependencies**: Spring Boot 4.1.2 (`webmvc`, `validation`, `data-jpa`, `flyway`,
`actuator`), Spring Modulith (BOM ya importado en `pom.xml`), springdoc-openapi, Hibernate 7,
Jackson 3. **Sin dependencias nuevas**: `pom.xml` no cambia.

**Storage**: PostgreSQL 17. Nueva migración `V7__cart_schema.sql` (`cart_cart`, `cart_line`);
`V1`–`V6` no se tocan. `ddl-auto=validate`, `open-in-view=false`. El carrito no guarda dinero; los
importes de la respuesta son `BigDecimal` de escala 2.

**Testing**: JUnit 5 + AssertJ + Mockito (dominio y casos de uso); `@WebMvcTest` + `@MockitoBean`
(controller); `@DataJpaTest` + Testcontainers `postgres:17.12` (adaptador); `@SpringBootTest(RANDOM_PORT)`
+ `RestTestClient` (flujo con cookie y concurrencia, como `OrderConcurrencyIT`); ArchUnit y Modulith
`verify()` existentes.

**Target Platform**: servidor Linux en contenedor; local con Docker Compose (perfil `dev`, puerto
5271; Postgres local en `DB_PORT=55432`).

**Project Type**: web-service (monolito modular).

**Performance Goals**: cada ruta < 1 s en local (SC-007). Por petición: una consulta de variantes al
catálogo para pintar el carrito (sin N+1), una lectura de stock y, al escribir, un bloqueo de fila.

**Constraints**: front sin cambios (FR-019, FR-020); forma `Cart` exacta del contrato; ningún error
modifica el carrito (SC-004); añadidos simultáneos sin perder unidades (SC-005); cierre el
2026-12-10.

**Scale/Scope**: 4 rutas (1 existente), 1 migración, 2 tablas, 1 método nuevo en `InventoryApi`,
~20 clases de producción nuevas o reescritas en `cart` y ~10 de test.

Sin `NEEDS CLARIFICATION`. La condición de la spec sobre un SKU sin fila de stock queda resuelta en
[research.md](research.md) R5: hoy `POST /orders` responde 409 `OUT_OF_STOCK` en ese caso, igual que
el supuesto de la spec, así que no se corrige nada.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.* Contrastado con la
constitución **v1.4.1** (2026-12-04).

| Principio | Cómo lo cumple este plan | Estado |
|---|---|---|
| I. Contrato primero | Las tres rutas nuevas y `{ totalItems }` entran en `docs/api-contract.md` y en la ADR 0011 (Actualización 2026-12-04) **antes** del código (FR-026). No hay códigos de error nuevos: `VALIDATION_ERROR`, `MALFORMED_REQUEST`, `VARIANT_NOT_FOUND` y `OUT_OF_STOCK` ya existen. Respuestas con records de `infrastructure.web.dto`, nunca entidades. Un `@WebMvcTest` por ruta. | ✅ (contrato antes del código) |
| II. Monolito modular + hexagonal | `cart` mantiene `api`/`domain`/`application`/`infrastructure`. Los controllers solo llaman a `*UseCase`. `cart` usa solo `catalog.api`, `inventory.api` y `shared`; se declara en `cart/package-info.java`. La flecha nueva la registra la ADR 0011 (la skill `modular-architecture` exige ADR). `shared` gana un `ErrorKind` más dentro de su jerarquía de errores (R7), que el principio II ya permite y que se menciona en la ADR 0011. `shared` gana también `ClockConfiguration` (R9), que **no** está en la lista cerrada de la v1.4.1: se añade en la misma enmienda 1.5.0. | ⚠️ → ✅ tras la enmienda 1.5.0 (tarea 1) |
| III. Pruebas primero | El orden es dominio (`Cart`, `CartAmounts`) → casos de uso → adaptador JPA → controller → IT de punta a punta, y cada paso empieza en rojo. Testcontainers con PostgreSQL real. Regresión .NET "quitar un SKU vaciaba el carrito" con `@DisplayName("regresión: …")` en dominio e IT. | ✅ |
| IV. Datos | Tablas `cart_cart` y `cart_line`, sin FKs ni JOINs a otros módulos; la FK `cart_line → cart_cart` es interna. `V7` nueva; ninguna migración aplicada se edita. El carrito **no guarda precios**: salen del catálogo al leer (FR-003). | ✅ |
| V. Eventos internos | Sin eventos nuevos. `cart` no escucha `OrderPlaced` (D4) y `order` no depende de `cart`. No aparece ningún ciclo. | ✅ |
| VI. Seguridad proporcionada | **Hoy dice "el carrito no está en servidor"**. La enmienda MINOR a 1.5.0 (D2) es la primera tarea, antes de cualquier código. La sesión usa `SessionCookies` sin cambios. Cada sesión solo lee y escribe su fila (`WHERE session_id = ?`). Bean Validation en cuerpo y ruta. Límites D9 contra crecimiento sin control. 413 por el filtro existente. | ⚠️ → ✅ tras la enmienda 1.5.0 (tarea 1) |
| VII. Simplicidad y plazo | Sin dependencias, sin reserva de stock, sin caché, sin purga (D10, fila 010). La tabla `cart_cart` y el bloqueo de fila se justifican en Complexity Tracking. | ✅ (1 justificación) |
| VIII. Entregable y operable | Sin propiedades nuevas ni cambios en Docker o health. | ✅ |
| Restricciones técnicas | Boot 4.1.2 con la skill `spring-boot-4-notes` aplicada: Jackson 3 (anotaciones en `com.fasterxml.jackson.annotation`), `@MockitoBean`, Testcontainers 2.x ya configurado. | ✅ |
| Flujo | Rama `005-carrito-servidor`, un PR, conventional commits. Enmienda de constitución registrada con la Actualización 2026-12-04 de la ADR 0011 (Gobernanza). | ✅ |

**Resultado**: pasa con una condición. La enmienda 1.5.0 va primero (D2, FR-026): principio VI
(carrito en servidor) y principio II (`ClockConfiguration` en la lista de `shared`). Ninguna tarea de
código puede ir antes. `/speckit-tasks` lo pone como fase 0 bloqueante.

**Re-check post-diseño (Fase 1)**:
- [data-model.md](data-model.md): dos tablas con prefijo `cart_`, sin FKs fuera del módulo,
  `quantity BETWEEN 1 AND 99` y PK `(session_id, sku)` (FR-021).
- [contracts/cart-api.md](contracts/cart-api.md): solo campos del modelo `Cart`/`CartItem` del front
  y `{ totalItems }` de D5; solo códigos de la tabla de errores.
- [contracts/module-apis.md](contracts/module-apis.md): `InventoryApi` gana una lectura; `CatalogApi`
  no cambia.
- La regla "de Spring solo `@Service`/`@Transactional` en `application`" obliga a que el bloqueo viva
  en el adaptador de persistencia (puerto `CartRepository.lockOrCreate`). Así se hace.
- El reloj de `addedAt` se resuelve sin un segundo bean `Clock` que rompa la inyección de `order`:
  hay un único bean en `shared.infrastructure.config.ClockConfiguration` (R9).
  `OrderPlacedEventIT` lo verifica.
- Ningún componente fuera de alcance. Sigue en ✅.

## Project Structure

### Documentation (this feature)

```text
specs/005-carrito-servidor/
├── plan.md              # este archivo
├── research.md          # Fase 0: R1–R12
├── data-model.md        # Fase 1: agregado, puertos, tablas, V7, mapeos
├── quickstart.md        # Fase 1: guía de validación ejecutable (curl + front real)
├── contracts/
│   ├── cart-api.md      # GET /cart, GET /cart/mini, POST /cart/items, DELETE /cart/items/{sku}
│   └── module-apis.md   # InventoryApi.availableUnits (nueva), CatalogApi (sin cambios)
├── checklists/          # de /speckit-specify
└── tasks.md             # Fase 2 (/speckit-tasks; no lo crea este comando)
```

### Source Code (repository root)

```text
src/main/java/com/tractorstore/
├── shared/
│   ├── package-info.java                          # comentario: + ClockConfiguration
│   ├── infrastructure/config/ClockConfiguration.java   # NUEVA: único @Bean Clock (sale de order, R9)
│   ├── error/
│   │   ├── ErrorKind.java                         # + INVALID (→ 400)
│   │   └── InvalidRequestException.java           # NUEVA: base de 400 de negocio (R7)
│   └── infrastructure/web/GlobalExceptionHandler.java   # INVALID → 400 con su code
├── inventory/
│   ├── api/InventoryApi.java                      # + int availableUnits(String sku)
│   └── application/
│       ├── port/in/GetStockUseCase.java           # + int availableUnits(String sku)
│       └── service/GetStockService.java, InventoryApiAdapter.java
├── order/infrastructure/config/
│   └── OrderClockConfiguration.java               # SE BORRA (el Clock pasa a shared, R9)
└── cart/
    ├── package-info.java                          # allowedDependencies + catalog :: api, inventory :: api
    ├── domain/
    │   ├── model/Cart.java                        # REESCRITA: agregado con líneas, add/remove/totales
    │   ├── model/CartLine.java                    # NUEVA: sku, quantity 1–99, addedAt
    │   ├── model/CartAmounts.java                 # NUEVA: subTotal, tax 21 % HALF_UP, total
    │   ├── exception/VariantNotFoundException.java    # 404 VARIANT_NOT_FOUND
    │   ├── exception/OutOfStockException.java         # 409 OUT_OF_STOCK
    │   ├── exception/CartLimitExceededException.java  # 400 VALIDATION_ERROR (INVALID)
    │   └── port/out/CartRepository.java           # find, lockOrCreate, lock, save
    ├── application/
    │   ├── model/CartView.java                    # NUEVA: carrito con precios (items + importes)
    │   ├── port/in/GetCartUseCase.java            # get(UUID session) → CartView
    │   ├── port/in/AddCartItemUseCase.java        # add(UUID session, String sku) → CartView
    │   ├── port/in/RemoveCartItemUseCase.java     # remove(UUID session, String sku) → CartView
    │   └── service/
    │       ├── GetCartService.java                # readOnly; pinta con CartPricing
    │       ├── AddCartItemService.java            # catálogo → bloqueo → stock → Cart.add → save
    │       ├── RemoveCartItemService.java         # bloqueo (sin crear) → Cart.remove → save
    │       └── CartPricing.java                   # Cart + catalog.api → CartView (una consulta)
    └── infrastructure/
        ├── web/controller/CartController.java     # 4 rutas, resolveOrIssue antes del caso de uso; sin @Validated de clase (como CatalogController)
        ├── web/controller/CartPaths.java          # + ITEMS, MINI
        ├── web/dto/AddCartItemRequest.java        # NUEVA: { sku } con Bean Validation
        ├── web/dto/MiniCartResponse.java          # NUEVA: { totalItems }
        ├── web/dto/CartResponse.java, CartItemResponse.java   # sin cambios de forma
        ├── web/mapper/CartDtoMapper.java          # NUEVA: CartView → CartResponse
        └── persistence/
            ├── entity/CartEntity.java             # cart_cart + @ElementCollection cart_line
            ├── entity/CartLineEmbeddable.java
            ├── repository/JpaCartRepository.java  # insert ON CONFLICT DO NOTHING + @Lock
            └── adapter/CartRepositoryAdapter.java

src/main/resources/db/migration/V7__cart_schema.sql

src/test/java/com/tractorstore/
├── cart/domain/model/CartTest.java, CartAmountsTest.java        # reescrita / nueva
├── cart/application/service/GetCartServiceTest.java, AddCartItemServiceTest.java,
│                            RemoveCartItemServiceTest.java, CartPricingTest.java
├── cart/infrastructure/persistence/adapter/CartPersistenceIT.java
├── cart/infrastructure/web/controller/CartControllerTest.java   # reescrita
├── cart/CartApiIT.java                                          # ampliada
├── cart/CartConcurrencyIT.java                                  # NUEVA (SC-005): 2 POST simultáneos mismo SKU → 2 uds (R2)
├── cart/CartTestData.java                                       # NUEVA: siembra y limpieza (también order_* y event_publication)
├── order/OrderTestData.java                                     # usa StockSeed; ningún *Test/*IT de pedidos cambia
├── inventory/application/service/GetStockServiceTest.java, InventoryApiAdapterTest.java  # + availableUnits
├── shared/infrastructure/web/GlobalExceptionHandlerTest.java    # + INVALID → 400
└── order/OrderPlacedEventIT.java                                # sin cambios: verifica el Clock de shared (R9)

src/test/java/testsupport/                                       # fuera de com.tractorstore, como archfixtures (002)
└── StockSeed.java, StockSeedTest.java                           # NUEVA: insert() del seed de V4, común a order y cart (analyze M2)
```

Documentación que se toca antes del código (FR-026): `.specify/memory/constitution.md` (1.5.0:
principio VI y `ClockConfiguration` en el principio II), `docs/adr/0011-…md` (Actualización
2026-12-04, que menciona también `ErrorKind.INVALID`, R7), `docs/api-contract.md`, `docs/requisitos.md`,
`docs/backlog.md`, skills `api-contract` y `modular-architecture` (tabla de dependencias de `cart`)
y, si lo menciona, `CLAUDE.md`.

**Structure Decision**: un único proyecto Maven (monolito modular). Todo el código nuevo vive en el
módulo `cart` con la estructura estándar de la skill `hexagonal-architecture`. Fuera de `cart` solo
cambian una lectura en `inventory`, un `ErrorKind` en `shared` y el bean `Clock`, que pasa de `order`
a `shared.infrastructure.config`.

## Complexity Tracking

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| Tabla `cart_cart` con solo `session_id` y bloqueo `SELECT … FOR NO KEY UPDATE` por sesión | FR-008/SC-005 (dos añadidos simultáneos → cantidad 2) y el límite de 50 líneas con dos SKUs nuevos a la vez, manteniendo las reglas en el dominio (FR-014) | Un `UPSERT … quantity + 1` atómico en SQL saca límites y stock del dominio y no protege el límite de líneas; el bloqueo optimista con `@Version` exige lógica de reintento; `pg_advisory_xact_lock` es SQL nativo opaco (R2) |
| `ClockConfiguration` nueva en `shared.infrastructure.config` (amplía la lista cerrada del principio II en la 1.5.0) | `cart` necesita un reloj para `addedAt` y un segundo bean `Clock` rompería la inyección por tipo de `PlaceOrderService` (R9) | Un `Clock` propio en `cart` necesita `@Qualifier`, que la regla ArchUnit de `application` prohíbe; reutilizar el bean de `order` crea un acoplamiento invisible para Modulith; un `@Bean` en `TractorStoreApplication` queda en el paquete raíz, fuera de todo módulo (review 006 #1) |
