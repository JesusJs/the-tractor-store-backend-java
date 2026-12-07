# Revisión 005 — 2026-12-07

Revisores: spec-reviewer, architecture-reviewer, security-reviewer. `./mvnw -q verify`: **OK (exit 0)**, sin hallazgo BLOQUEANTE.

Descartados tras comprobar el código:
- ALTA "formato sin aplicar" (architecture-reviewer): `spotless:check` corre en `validate` y `verify` pasó.
- BAJA "`ErrorKind`/`InvalidRequestException` sin registro": ya constan en ADR 0011 (actualización 2026-12-04, línea 104).

| # | Severidad | Revisor | Archivo:línea | Hallazgo | Propuesta |
|---|---|---|---|---|---|
| 1 | MEDIA | spec | `AddCartItemService.java:42-48`; `CartApiIT.java:268-285` | La Javadoc afirma "misma transacción", pero el único test de rollback falla antes del `save`. No hay test de fallo después del punto crítico (p. ej. `CatalogApi.findVariants` lanzando en `CartPricing`). | IT con `@MockitoBean` de `CatalogApi` que falle en la segunda llamada y afirme que `cart_cart`/`cart_line` no cambian. |
| 2 | MEDIA | spec | `CartApiIT.java:144-157` | P1-4 y SC-006 piden que una sesión no vea **ni modifique** el carrito de otra; solo se prueba la lectura. | IT: A con 2 líneas; B hace `DELETE` y `POST`; afirmar que las líneas de A no cambian. |
| 3 | MEDIA | spec, architecture | `CartConcurrencyIT.java:92` | `start.await()` sin timeout (el check exige timeout en cada espera). Mismo patrón en `OrderConcurrencyIT:58`. | `assertThat(start.await(5, SECONDS)).isTrue()` dentro del `Callable`. |
| 4 | MEDIA | security | `CatalogController.java:89,112,133`; `OrderController.java:107` | Validación incoherente del mismo dato: carrito e inventario usan `InputPatterns.CATALOG_ID`; catálogo (path y `?skus=`) solo `@Size`, y `GET /orders/{id}` sin restricción. (Código de specs anteriores, pero el check aplica.) | `@Pattern(CATALOG_ID)` en los tres parámetros del catálogo (y por elemento de `skus`) y patrón compartido para el id de pedido; o diferirlo con fila en `backlog.md`. |
| 5 | MEDIA | security | `JpaCartRepository.java:22-25`; `V7__cart_schema.sql:7` | Cualquier UUID válido crea `cart_cart`/`cart_line`; sin TTL ni límite de carritos, la BD puede crecer sin tope. Purga diferida (backlog fila 010, 2026-12-15). | Dejar documentado como riesgo aceptado del demo; mitigación barata: purga por `added_at` o límite en el ingress. |
| 6 | MEDIA | security | `application-prod.yml:8-9`; `application-dev.yml` | `server.port` y `server.forward-headers-strategy` cambian por perfil sin test (el check lo exige). Ya diferido al 2026-12-15 (issue #12). | Test análogo a `SessionCookieProfileTests`, o citar el diferimiento en `tasks.md`. |
| 7 | MEDIA | spec, architecture, security | `CartApiIT.java:106-132,232,242`; `CartConcurrencyIT.java:49,62` | Precios y SKU del seed del catálogo (5700, 5000, `CL-01-GR`, `AU-07-YE`, totales derivados) escritos a mano. `StockSeed` solo cubre el stock. | Constantes únicas en `CartTestData` o fixture análoga a `StockSeed`. |
| 8 | BAJA | spec | `CartApiIT.java:332,431-439` | Concurrencia solo add contra add; el test de 50 líneas no afirma que `CL-01-GR` quedó en cantidad 2. | Afirmar `expected("CL-01-GR", 2)`; valorar límite 99 en carrera. |
| 9 | BAJA | spec | `CartApiIT.java:431-451`; `CartControllerTest.java:325-333` | `DELETE` con SKU inválido: el IT solo prueba 21 caracteres y no comprueba ausencia de `Set-Cookie` ni que el valor no se refleje. | `header().doesNotExist(SET_COOKIE)` y `not(containsString(sku))`. |
| 10 | BAJA | spec | `CartControllerTest.java:216,314`; `CartApiIT.java:363,442` | P2-14: cookie inválida solo probada en `GET /cart`, no en `POST` ni `DELETE`. | Caso parametrizado con `ts_session=no-uuid`. |
| 11 | BAJA | spec | `CartController.java:150`; `RequestLimitsIT.java` | El 413 de `POST /cart/items` solo se verifica en OpenAPI; ningún test lo ejerce contra la ruta del carrito. | Caso de 65 KB contra `/api/v1/cart/items`. |
| 12 | BAJA | architecture | `CartPersistenceIT.java:42-44,147-165` | `INSERT` de `cart_cart`/`cart_line` repetidos a mano; ya existe `CartTestData.seedLine`. | Reutilizar `seedLine`. |
| 13 | BAJA | security | `RequestBodyLimitFilter.java:49-63` | Solo limita con `Content-Length` o chunked; un body sin ambos (posible con HTTP/2, no activo) pasa. | Documentar en ADR 0012 que HTTP/2 no está habilitado, o contar bytes leídos. |
| 14 | BAJA | security | `compose.yaml:55`; `.github/dependabot.yml` | `postgres:17.12` sin digest y sin ecosistema docker en dependabot. Diferido (issue #12, 2026-12-15). | Fijar digest al cerrar #12. |
| 15 | BAJA | security | `compose.yaml:86` | Servicio `app` con `DB_PASSWORD=tractor` por defecto (loopback, documentado). | Exigir `DB_PASSWORD` sin default si se despliega fuera del portátil. |

Notas:
- Cobertura de criterios de aceptación: 19/22; parciales P1-4, P2-13 y P2-14 (hallazgos 2, 9 y 10).
- El spec-reviewer revisó `0514ded..HEAD` porque `main...HEAD` arrastra commits de 006; los demás revisaron el diff completo. Los hallazgos 13-15 y parte del 6 corresponden a 006.
- No se verificó línea por línea que cada test afirme exactamente lo que pide la spec (muestreo de FR-002 a FR-018, SC-004, SC-005).
- Credenciales: solo `tractor/tractor` públicas de desarrollo; sin secretos en el diff.

## Decisiones (2026-12-07)

| # | Decisión | Resolución |
|---|---|---|
| 1 | Corregir | `CartRollbackIT` (commit `5e014bd`): `CatalogApi` espiado; la segunda llamada a `findVariants` (el pintado, justo después de `save`) lanza. Afirma que se alcanzó el pintado (`times(2)`, así el rollback no es un fallo previo) y que no queda fila en `cart_cart`/`cart_line` (sesión nueva) ni cambia la cantidad (línea existente). Rojo comprobado: sin `@Transactional` en `AddCartItemService` los dos tests fallan (la petición ya no llega al pintado); es una mutación débil, porque el bloqueo exige transacción y falla antes. |
| 2 | Corregir | `CartApiIT.anotherSessionCannotModifyTheCartOfTheOwner` (`d0b8bce`): `POST` y `DELETE` con otra cookie, sobre los mismos SKU, no tocan las líneas del dueño. Sin rojo previo: la regresión no existía (prueba de salvaguarda sobre comportamiento ya correcto). |
| 3 | Corregir | `start.await(10, SECONDS)` dentro de la tarea (`4b1c487`). |
| 7 | Corregir | Los SKU son tres constantes en `CartTestData`; precio, nombre del producto e imagen se leen de `catalog_variant`, y los totales se derivan (IVA 21 % `HALF_UP`) en `CartTestData.amounts` (`4b1c487`). No hay literales de precio ni de totales en `CartApiIT`. |
| 8 | Corregido (parte) | `fiftyLinesRejectANewSkuButAcceptAnExistingOne` afirma cantidad 2 de la línea existente (`d0b8bce`). **Diferido** a la issue #13, **2026-12-15**: límite de 99 unidades y add/remove en carrera. |
| 9 | Corregir | `DELETE` con SKU inválido (3 valores): 400 `VALIDATION_ERROR`, sin `Set-Cookie` y sin reflejar el valor (`d0b8bce`). |
| 10 | Corregir | `POST` y `DELETE` con `ts_session=no-uuid` emiten sesión nueva y actúan sobre ella (`d0b8bce`). |
| 11 | Corregir | `RequestLimitsIT.bodyOverTheLimitOnTheCartRouteIsRejected`: 413 `PAYLOAD_TOO_LARGE` contra `/api/v1/cart/items` (`9ede7cb`). |
| 12 | Corregir | `CartPersistenceIT` reutiliza `CartTestData.seedLine` (`9bca717`). |
| 4 | Diferir | Issue #13, **2026-12-15**. Matiz: `docs/api-contract.md` documenta que `{id}`, `{filter}` y `?skus=` del catálogo solo se limitan por longitud (excepción del contrato); lo pendiente de verdad es el `{id}` de `GET /orders/{id}` y decidir si el catálogo adopta el patrón. |
| 5 | Ya diferido | Fila 010 de `docs/backlog.md`: purga de carritos abandonados (D10), **2026-12-15**. |
| 6, 13, 14, 15 | Diferir | Issue #12, **2026-12-15** (fila 010 de `docs/backlog.md`). |
