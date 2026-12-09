---
name: modular-architecture
description: Reglas del monolito modular con Spring Modulith 2 (módulos, API pública, eventos, verify). Cárgala al crear clases que cruzan módulos, publicar o escuchar eventos, o tocar package-info.
---
# Monolito modular con Spring Modulith

## Módulos y dependencias permitidas
| Módulo | Puede usar | Publica |
|---|---|---|
| catalog | shared | — |
| inventory | shared | — |
| cart | catalog.api (precio, nombres e imagen al pintar), inventory.api (`availableUnits`, solo lectura), shared (cookie de sesión, reloj; ADR 0011, Actualización 2026-12-04) | — |
| order | catalog.api (precio, nombre e imagen de la variante), inventory.api (validar y descontar stock, síncrono y en la misma transacción; ADR 0011), shared | `OrderPlaced` |
| notifications | eventos de order | — |

Solo `notifications` escucha `OrderPlaced` (log "email enviado"). `inventory` **no** lo escucha: `order` descuenta el stock vía `inventory.api` con un `UPDATE` condicional (ADR 0011, evita el ciclo order ↔ inventory). `order` ya no usa `cart.api` (la ADR 0007 está reemplazada).
`shared` es `OPEN` y técnico (errores, `traceId`, CORS, sesión por cookie, validación técnica de entrada, cabeceras de seguridad, límite de cuerpo, comprobación de las variables de `prod` y el reloj único `ClockConfiguration`; ADR 0009, 0011 y 0012; lista cerrada en el principio II de la constitución): cada módulo que lo use lo declara en `allowedDependencies`.
No hay ciclos. Si necesitas una flecha nueva, crea una ADR antes.

## Mecánica
- Raíz del módulo `com.tractorstore.<m>` con `package-info.java` anotado `@org.springframework.modulith.ApplicationModule(displayName = "...")`.
- Todo subpaquete es interno por defecto. Lo público va en `<m>.api` con `@org.springframework.modulith.NamedInterface("api")` en su `package-info.java`.
- `api` contiene: interfaz `XxxApi` (implementada en `application`), records de intercambio (`VariantInfo`, `CartSnapshot`...) y eventos (`OrderPlaced`). Nunca entidades ni tipos de dominio internos.
- Referencias entre módulos **por id** (sku, storeId), nunca por objeto de otro módulo.
- Eventos: records inmutables en pasado con lo necesario para el consumidor (orderId, sessionId, líneas sku+qty). Publica con `ApplicationEventPublisher` desde el caso de uso transaccional. Consume con `@ApplicationModuleListener`.
- Event Publication Registry: `spring-modulith-starter-jpa`; crea la tabla con una migración Flyway copiando el DDL de PostgreSQL de la versión exacta de Modulith que uses (está en el jar `spring-modulith-events-jdbc`/docs; el esquema cambió en la 2.0). No actives la inicialización automática de esquema.
- Tests: `ApplicationModules.of(TractorStoreApplication.class).verify()`; `@ApplicationModuleTest` + `Scenario` para probar publicación/consumo de eventos.
