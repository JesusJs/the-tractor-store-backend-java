# Data Model: Carrito en servidor (005\*)

Fase 1 del plan. Nombres de código en inglés. Las decisiones están en [research.md](research.md).

## 1. Dominio (`cart.domain`, Java puro)

### `Cart` (agregado, `domain/model`)

| Campo | Tipo | Regla |
|---|---|---|
| `sessionId` | `UUID` | no nulo |
| `lines` | `List<CartLine>` | orden de primer añadido (FR-005); como mucho una línea por SKU; como mucho `MAX_LINES` |

Constantes: `MAX_LINES = 50`, `MAX_QUANTITY = 99` (D9).

Operaciones:

| Operación | Comportamiento | Errores (en este orden) |
|---|---|---|
| `static Cart empty(UUID sessionId)` | carrito sin líneas | — |
| `static Cart restore(UUID sessionId, List<CartLine> lines)` | reconstruye el carrito guardado en el orden recibido (lo usa el adaptador de persistencia) | `sessionId` nulo, SKU duplicado o más de `MAX_LINES` líneas → `IllegalArgumentException`/`NullPointerException` (dato corrupto, no error de negocio) |
| `void add(String sku, int availableUnits, Instant now)` | si hay línea del SKU, `quantity + 1` sin moverla; si no, añade al final `CartLine(sku, 1, now)` | SKU nuevo con 50 líneas, o línea con 99 → `CartLimitExceededException` (400). Después, `quantity actual + 1 > availableUnits` → `OutOfStockException` (409). Ante un error el carrito no cambia |
| `void remove(String sku)` | quita la línea del SKU con toda su cantidad; si no está, no hace nada (D7) | — |
| `int totalItems()` | Σ cantidades | — |
| `List<CartLine> lines()` | copia inmutable en orden | — |

### `CartLine` (valor, `domain/model`)

| Campo | Tipo | Regla |
|---|---|---|
| `sku` | `String` | no vacío, ≤ 20 |
| `quantity` | `int` | 1–99 |
| `addedAt` | `Instant` | no nulo; truncado a microsegundos al crearse (R4) |

`CartLine increment()` devuelve una línea con `quantity + 1` y el mismo `addedAt`.

### `CartAmounts` (valor, `domain/model`)

`record CartAmounts(BigDecimal subTotal, BigDecimal tax, BigDecimal total)`, todos con escala 2.

- `static CartAmounts of(List<PricedQuantity> lines)` con `record PricedQuantity(BigDecimal unitPrice, int quantity)`.
- `subTotal = Σ unitPrice × quantity`; `tax = subTotal × 0.21` con `setScale(2, HALF_UP)`;
  `total = subTotal + tax` (FR-004, R11).
- Vacío → `0.00 / 0.00 / 0.00`. En JSON sale como `0.00` (Jackson escribe `BigDecimal` con su escala), numéricamente igual al `0` del
  contrato.

### Excepciones (`domain/exception`)

| Clase | Base (`shared.error`) | `code` | HTTP |
|---|---|---|---|
| `VariantNotFoundException(sku)` | `NotFoundException` | `VARIANT_NOT_FOUND` | 404 |
| `OutOfStockException(sku)` | `ConflictException` | `OUT_OF_STOCK` | 409 |
| `CartLimitExceededException` (`lines()` / `quantity()`) | `InvalidRequestException` (nueva, `ErrorKind.INVALID`) | `VALIDATION_ERROR` | 400 |

Los mensajes de 404 y 409 citan el SKU, como en `order` (el SKU ya ha pasado la validación de
formato). El de 400 es fijo y no refleja nada recibido.

### Puerto de salida (`domain/port/out/CartRepository`)

```java
Optional<Cart> findBySession(UUID sessionId);        // lectura, sin bloqueo
Cart lockOrCreate(UUID sessionId);                    // INSERT … ON CONFLICT DO NOTHING + FOR NO KEY UPDATE (R2)
Optional<Cart> lock(UUID sessionId);                  // FOR NO KEY UPDATE, sin crear
void save(Cart cart);                                 // reemplaza las líneas de la sesión
```

`lockOrCreate` y `lock` exigen una transacción activa (la del caso de uso).

## 2. Aplicación (`cart.application`)

### Modelo de lectura (`application/model/CartView`)

```java
record CartView(List<Item> items, int totalItems, BigDecimal subTotal, BigDecimal tax, BigDecimal total) {
  record Item(String productId, String sku, String productName, String variantName,
              BigDecimal price, int quantity, String image) {}
}
```

### Puertos de entrada (`application/port/in`)

| Interfaz | Método | Transacción |
|---|---|---|
| `GetCartUseCase` | `CartView get(UUID sessionId)` | `readOnly` |
| `AddCartItemUseCase` | `CartView add(UUID sessionId, String sku)` | lectura-escritura |
| `RemoveCartItemUseCase` | `CartView remove(UUID sessionId, String sku)` | lectura-escritura |

El mini-cart reutiliza `GetCartUseCase` (R12).

### Servicios (`application/service`, package-private)

- `CartPricing` (`@Service`, sin transacción propia): `CartView price(Cart)`. Hace **una** llamada a
  `catalog.findVariants(skus)`, omite las líneas cuyo SKU no vuelve (R12), mantiene el orden del
  carrito y calcula `CartAmounts`.
- `GetCartService`: `findBySession` → `orElse(Cart.empty)` → `CartPricing`.
- `AddCartItemService`: ver el orden de R8. Recibe `CatalogApi`, `InventoryApi`, `CartRepository`,
  `CartPricing` y `Clock`.
- `RemoveCartItemService`: `lock(session)`. Si existe: `remove` → `save` → `CartPricing`. Si no:
  `Cart.empty` → `CartPricing`, sin escribir nada.

## 3. Persistencia (`cart.infrastructure.persistence`)

| Clase | Mapeo |
|---|---|
| `CartEntity` | `@Entity @Table(name = "cart_cart")`; `@Id UUID sessionId`; `@ElementCollection @CollectionTable(name = "cart_line", joinColumns = @JoinColumn(name = "session_id")) List<CartLineEmbeddable> lines` |
| `CartLineEmbeddable` | `@Embeddable`: `sku`, `quantity`, `addedAt` (`added_at`) |
| `JpaCartRepository` | `JpaRepository<CartEntity, UUID>` + `@Modifying @Query(nativeQuery = true) insertIfAbsent(UUID)` + `@Lock(PESSIMISTIC_WRITE) Optional<CartEntity> findLockedBySessionId(UUID)` |
| `CartRepositoryAdapter` | implementa `CartRepository`; ordena las líneas por `addedAt`, desempata por `sku` (R4) y mapea entidad ↔ dominio |

## 4. Tablas (`V7__cart_schema.sql`)

```text
cart_cart
  session_id  UUID          PRIMARY KEY

cart_line
  session_id  UUID          NOT NULL REFERENCES cart_cart (session_id)   -- FK interna del módulo
  sku         VARCHAR(20)   NOT NULL                                     -- id del catálogo, sin FK (principio IV)
  quantity    INTEGER       NOT NULL CHECK (quantity BETWEEN 1 AND 99)
  added_at    TIMESTAMP WITH TIME ZONE NOT NULL
  PRIMARY KEY (session_id, sku)
```

Sin índice extra: la PK `(session_id, sku)` ya cubre la búsqueda por sesión. Sin dataset: los
carritos nacen vacíos. Los carritos abandonados se conservan hasta la purga de la fila 010 (D10).

## 5. Cambios fuera de `cart`

| Módulo | Cambio |
|---|---|
| `inventory.api.InventoryApi` | `int availableUnits(String sku)`: 0 si no hay fila (R5, R6) |
| `inventory.application.port.in.GetStockUseCase` | `int availableUnits(String sku)`; `get` no cambia |
| `shared.error` | `ErrorKind.INVALID` + `InvalidRequestException` (R7) |
| `shared.infrastructure.web.GlobalExceptionHandler` | `INVALID → 400` con el `code` de la excepción |
| `shared.infrastructure.config.ClockConfiguration` (nueva) / `order.infrastructure.config` | el único `@Bean Clock` pasa de `OrderClockConfiguration` (se borra) a `shared` (R9) |
| `cart/package-info.java` | `allowedDependencies = {"catalog :: api", "inventory :: api", "shared"}` |

## 6. Mapeo a HTTP (`cart.infrastructure.web`)

| Origen | Destino |
|---|---|
| `CartView` | `CartResponse(items, totalItems, subTotal, tax, total)` |
| `CartView.Item` | `CartItemResponse(productId, variantId = sku, productName, variantName, price, quantity, image)` |
| `CartView.totalItems` | `MiniCartResponse(totalItems)` |
| ruta `DELETE /cart/items/{sku}` | `@PathVariable @Size(max = 20) @Pattern(InputPatterns.CATALOG_ID) String sku` en el propio parámetro y **sin** `@Validated` en la clase: la validación integrada de Spring MVC lanza `HandlerMethodValidationException` → 400 `VALIDATION_ERROR` (como `CatalogController`) |
| cuerpo `POST /cart/items` | `AddCartItemRequest(@NotBlank @Size(max = 20) @Pattern(InputPatterns.CATALOG_ID) String sku)`, `@JsonIgnoreProperties(ignoreUnknown = true)` (ignora `quantity`, `price`…) |

## 7. Transiciones de estado del carrito

```text
(sin fila) ──POST válido──▶ cart_cart + 1 línea (qty 1)
línea qty n ──POST mismo SKU (n < 99, n + 1 ≤ stock)──▶ qty n + 1
línea ──DELETE {sku}──▶ sin esa línea (cart_cart se conserva, aunque quede vacío)
cualquier error ──▶ sin cambios (rollback, incluida la fila cart_cart nueva)
```
