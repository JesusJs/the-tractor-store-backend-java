# Contrato: API del carrito (005\*)

Amplía la sección Cart de `docs/api-contract.md` (se copia allí antes del código, FR-026). Prefijo
`/api/v1`, JSON UTF-8 y error único `{ code, message, details?, traceId }` con cabecera
`X-Trace-Id`. No hay campos ni códigos de error nuevos.

## Modelos

```ts
CartItem      { productId: string; variantId: string /* SKU */; productName: string; variantName: string;
                price: number /* precio real de la variante */; quantity: number; image: string }
Cart          { items: CartItem[]; totalItems: number; subTotal: number; tax: number; total: number }
MiniCart      { totalItems: number }                       // D5
AddItemBody   { sku: string }                              // otros campos se ignoran
```

- `items` en orden de primer añadido de cada SKU. Sumar unidades no cambia la posición.
- `price`, `productId`, `productName`, `variantName` e `image` salen del catálogo **al leer**.
- `totalItems = Σ quantity`; `subTotal = Σ price × quantity`; `tax = subTotal × 0,21` (2 decimales,
  `HALF_UP`); `total = subTotal + tax`.
- Las líneas cuyo SKU ya no está en el catálogo se omiten y no cuentan.

## Cookie `ts_session`

Las cuatro rutas leen la cookie. Si falta o no es un UUID canónico, la petición actúa sobre el
carrito vacío de una sesión nueva y la respuesta lleva
`Set-Cookie: ts_session=<uuid>; Path=/; HttpOnly; SameSite=Lax` (`Secure` en `prod`, sin
`Max-Age`). Esto vale para toda respuesta que llegue al controller: 200, 404, 409, 500 y el 400 de
límites, que nace en el dominio. Un **400 de validación o de cuerpo ilegible no la lleva**, como en
`POST /orders` (FR-002, research R10).

## Rutas

### `GET /api/v1/cart`

| Caso | Respuesta |
|---|---|
| Sesión sin líneas, sin cookie o con cookie inválida | 200 `{ "items": [], "totalItems": 0, "subTotal": 0.00, "tax": 0.00, "total": 0.00 }` |
| Sesión con líneas | 200 `Cart` con las líneas y totales |
| BD caída | 500 `INTERNAL_ERROR` |

El front actual solo la llama para obtener la cookie e ignora el cuerpo (FR-020).

### `GET /api/v1/cart/mini`

| Caso | Respuesta |
|---|---|
| Cualquier sesión | 200 `{ "totalItems": n }`, igual al `totalItems` de `GET /cart` (0 si vacío) |
| BD caída | 500 `INTERNAL_ERROR` |

### `POST /api/v1/cart/items`

Cuerpo `{ "sku": "CL-01-GR" }`. Suma **una** unidad: crea la línea con cantidad 1 o incrementa la
existente. Campos extra (`quantity`, `price`…) se ignoran.

Comprobaciones, en este orden. Se devuelve el primer error y **ningún error modifica el carrito**:

| # | Condición | Respuesta |
|---|---|---|
| 1 | Cuerpo ilegible, o `sku` número/decimal/booleano JSON | 400 `MALFORMED_REQUEST` |
| 2 | `sku` ausente, vacío, > 20 caracteres o con caracteres que no son letras, dígitos ni `-` | 400 `VALIDATION_ERROR` (`details.sku` con el mensaje de la regla; nunca el valor recibido) |
| 3 | SKU no existe en el catálogo (comparación exacta, `cl-01-gr` no existe) | 404 `VARIANT_NOT_FOUND` |
| 4 | SKU nuevo y el carrito ya tiene 50 líneas, o la línea ya tiene 99 unidades | 400 `VALIDATION_ERROR` (sin `details`) |
| 5 | `cantidad en carrito + 1 > stock` (sin fila de stock = 0) | 409 `OUT_OF_STOCK` |
| — | Cuerpo > 64 KB | 413 `PAYLOAD_TOO_LARGE` (filtro existente, ADR 0012) |
| — | OK | **200** `Cart` completo (D8) |

Concurrencia: añadidos simultáneos de la misma sesión se serializan. Dos añadidos del mismo SKU
dejan cantidad 2. No se reserva stock (D6).

### `DELETE /api/v1/cart/items/{sku}`

| Caso | Respuesta |
|---|---|
| `{sku}` > 20 caracteres o con caracteres no permitidos | 400 `VALIDATION_ERROR` |
| SKU en el carrito | 200 `Cart` sin esa línea; las demás no cambian (**regresión .NET**) |
| SKU no está en el carrito (exista o no en el catálogo) | 200 `Cart` actual sin cambios (D7) |
| Último SKU del carrito | 200 carrito vacío con totales a 0 |

## Lo que **no** cambia

- `POST /api/v1/orders` y `GET /api/v1/orders/{id}`: el pedido usa las líneas del cuerpo, no lee
  ni vacía el carrito del servidor (D1, D4).
- `GET /api/v1/inventory/{sku}`: sin cambios.
