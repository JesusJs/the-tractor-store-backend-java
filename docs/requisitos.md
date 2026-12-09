# Requisitos del backend

Resumen de la *Guía de aprendizaje Tractor Store* (sesión 2, fases B1–B12; sesión 3, fases C1–C8), filtrado por las decisiones del proyecto. La guía completa (PDF) es la referencia; este archivo es lo que la IA debe leer.

## Funcionales
1. Servir el catálogo oficial del reto: categorías `classic` y `autonomous`, productos con variantes (SKU, color, precio, imagen) y highlights, tiendas físicas.
2. Recomendaciones por **distancia de color** a los SKUs dados.
3. Stock por SKU; el AddToCart muestra "out of stock".
4. Carrito anónimo por cookie de sesión: añadir (suma cantidad), quitar un SKU, ver carrito y mini-cart. **Cerrado en el backend** (spec 005\* `carrito-servidor`), **pendiente en el front** ([issue del front #1](https://github.com/JesusJs/the-tractore-store/issues/1)): ver la tabla de desviaciones.
5. Checkout: nombre, apellido y tienda de recogida (email opcional) → pedido consultable desde la página de thanks.
6. Al confirmar un pedido: el carrito se vacía, el stock se descuenta y se "envía" una notificación (log). **Vaciado al confirmar pendiente** (D4 de la 005\*, confirmada por el mentor el 2026-12-09, [review del PR #18](https://github.com/JesusJs/the-tractor-store-backend-java/pull/18#pullrequestreview-6261405470)): ligado al `CartService` del front, fila 010 de `docs/backlog.md`.

## No funcionales (de la guía)
- Java 21 idiomático: records para DTOs/valores, sealed y pattern matching donde aporte, `Optional` solo como retorno.
- Inyección por constructor. `@Transactional` en la capa de aplicación, nunca en controllers. OSIV desactivado.
- DTOs separados de entidades JPA; mapeo explícito.
- Flyway para todo el esquema; `ddl-auto=validate`.
- Bean Validation en entradas; manejo global de errores; traceId en logs (MDC) y respuestas.
- Pirámide de tests: unitarios sin Spring, slices (`@WebMvcTest`, `@DataJpaTest`), integración con Testcontainers, tests de arquitectura (Modulith + ArchUnit).
- Swagger UI con todos los endpoints.
- Actuator: health (liveness/readiness), info con versión (git SHA).
- Perfiles `dev`, `test`, `prod`; secretos solo por variables de entorno.
- Dockerfile multi-stage, usuario no-root, imagen < 300 MB.
- CI: formato → tests → arquitectura → build → imagen. CD: push a main → deploy → smoke test. **Desviación** por decisión del mentor: basta la demo local (ver la tabla de desviaciones).
- Documentación: README, ADRs (mín. monolito modular, eventos internos, Flyway), TESTING.md, DEPLOYMENT.md.

## Desviaciones conscientes respecto a la guía
| Guía | Proyecto | ADR |
|---|---|---|
| Spring Boot 3.x | Spring Boot 4.1.x (3.5 sin soporte OSS desde jun-2026) | 0006 |
| `/api/catalog/...` | `/api/v1/catalog/...` (lo que llama el front) | 0004 |
| Pedidos protegidos con JWT/Keycloak (B8) | Cookie de sesión, sin login | 0004 |
| Grafana, k6, caché | Fuera de alcance por plazo | — |
| SonarCloud (C2) con Quality Gate propio | SonarCloud con Sonar way (cobertura nueva ≥ 80 %; el plan gratuito no admite Quality Gate propio) | 0010 |
| Proyecto SonarCloud `tractor-store-backend` en la organización de Quind (C2) | Organización personal `jesusjs` (plan gratuito, repositorio público; acuerdo de meet4) | 0010 |
| Fly.io / Render (C5) | Azure Container Apps + Terraform + OIDC | 0005 |
| Paquetes `api`/`internal` (B9) | `api` + capas hexagonales internas | 0001 |
| Módulo Cart en el backend (sesión 2, tabla *Módulo Cart*): `GET /cart`, `GET /cart/mini`, `POST /cart/items` y `DELETE /cart/items/{sku}` por cookie; en la fase 7, `CartService` del front consumiéndolos | **Cerrada en el backend el 2026-12-04** (spec 005\*, ADR 0011, Actualización 2026-12-04; constitución 1.5.0): las 4 rutas por `ts_session`, con precio y stock como autoridad del backend (precio real de la variante de `catalog.api`, stock de `inventory.api`), límites de 50 líneas y 99 unidades; `POST /orders` no cambia y el vaciado al confirmar queda como deuda (D4). **Decisión del mentor (2026-12-09, [review del PR #18](https://github.com/JesusJs/the-tractor-store-backend-java/pull/18#pullrequestreview-6261405470))**: D1 y D4 de la spec 005\* quedan confirmadas, según lo acordado en la issue #7: `POST /orders` sigue recibiendo las líneas del front, ni lee ni vacía el carrito del servidor, y el vaciado al confirmar queda diferido. **Sigue abierta en el front** hasta su issue #1. Historia: **temporal**, por decisión del mentor (review del PR #5, A01): el carrito vive en `localStorage` del front y `GET /cart` solo crea `ts_session` y devuelve un carrito vacío. Efecto: en 7 de 23 productos (AU-02, AU-03, AU-04, AU-06, AU-07, CL-01, CL-08) el carrito muestra el precio "desde" y el recibo cobra el de la variante. **La spec 005\* `carrito-servidor` (2026-12-08, sujeta a confirmación con el mentor) la cierra solo en el backend**: los 4 endpoints con `ts_session`, precio real de la variante y stock. El `CartService` del front queda fuera de su alcance ([decisión del mentor en la issue #7](https://github.com/JesusJs/the-tractor-store-backend-java/issues/7#issuecomment-7393819217)), así que el front sigue con `localStorage` ([issue del front](https://github.com/JesusJs/the-tractore-store/issues/1)). Mitigación para la demo: SKUs cuyo precio coincide con el "desde" (`specs/004-inventario-pedidos/quickstart.md` §5.1) | 0011 |
| CD: push a main → deploy → smoke test (C5) y fecha de la fila 006\* (2026-12-02) | **Decisión del mentor (2026-12-03, [comentario en la issue #8](https://github.com/JesusJs/the-tractor-store-backend-java/issues/8#issuecomment-7393819600))**: el plan B, demo local por `docker compose` (spec 006\* `despliegue-local`), basta por ahora y cuenta para B12 (Dockerfile y compose con todo el stack). C5 (despliegue del back con URL pública en un proveedor) solo es requisito del «Aprobado», no del «Aprobado con condiciones». La parte Azure (Terraform, ACR, Container Apps, OIDC, CD con smoke test) queda en la 007\* `despliegue-azure`, condicionada a ir a por el «Aprobado» y sin fecha comprometida; reutiliza la imagen y el compose de la 006\* | 0005 (sin cambios: se secuencia, no se sustituye) |
