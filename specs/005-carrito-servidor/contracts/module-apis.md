# Contrato: caras públicas entre módulos (005\*)

Solo cambia `inventory.api`. Las dependencias permitidas pasan a ser (FR-022; se declaran en
`cart/package-info.java` y se registran en la Actualización 2026-12-04 de la ADR 0011):

```text
order         → catalog :: api, inventory :: api, shared     (sin cambios)
cart          → catalog :: api, inventory :: api, shared     (antes: shared)
inventory     → shared                                       (sin cambios)
catalog       → shared                                       (sin cambios)
notifications → order :: api                                 (sin cambios)
```

Sin ciclos: ni `catalog` ni `inventory` dependen de `cart`, `order` no depende de `cart` y `cart` no
escucha `OrderPlaced`. `ModularityTests.modulesRespectTheirBoundaries` lo verifica.

## `inventory.api.InventoryApi`

```java
public interface InventoryApi {

  /** Existing, unchanged (spec 004). */
  boolean decreaseStock(String sku, int quantity);

  /**
   * Units of {@code sku} left right now; 0 if the SKU has no stock row. Read only: it never
   * reserves or decreases stock. Joins the caller's transaction if there is one.
   */
  int availableUnits(String sku);
}
```

- Sin excepciones de negocio. Quien llama decide el error (`cart` → `OUT_OF_STOCK`).
- Una consulta por llamada (`findBySku`).
- "Sin fila = 0" se alinea con `decreaseStock`, que devuelve `false` sin fila (research R5).

## `catalog.api.CatalogApi` (sin cambios)

`cart` usa `findVariants(Collection<String> skus)`: una consulta por llamada, devuelve el precio
real de la variante y omite los SKUs desconocidos. No usa `storeExists`.
