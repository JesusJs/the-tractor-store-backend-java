# 0012 — Límite de cuerpo, `nosniff` y `PAYLOAD_TOO_LARGE` en la aplicación

- Estado: aceptada (aprobada 2026-12-04; ampliada el mismo día en la review 006: punto 5 de la Decisión)
- Fecha: 2026-12-04

## Contexto
La fila 006\* de `docs/backlog.md` (review del PR #5, A04; T075 de la 004) pedía dos protecciones **en el *ingress*** de Azure Container Apps: limitar el cuerpo de las peticiones a **64 KB** y añadir la cabecera `X-Content-Type-Options: nosniff`. Ninguna de las dos está hoy en la aplicación.

La spec 006\* `despliegue-local` es el plan B sin Azure (issue #8; desviación temporal en `docs/requisitos.md`): la demo se sirve con `docker compose` y **no hay *ingress* ni proxy delante**. Si las protecciones no se ponen en la aplicación, la demo no las tiene. La spec las pide así (FR-015 – FR-018):
- `X-Content-Type-Options: nosniff` en todas las respuestas, incluidas las de error, CORS y actuator.
- Un cuerpo de más de 65 536 bytes recibe 413 con el formato único de error y el código `PAYLOAD_TOO_LARGE`, antes de Spring MVC y también con `Transfer-Encoding: chunked`.
- Las dos piezas viven en `shared`.

Hechos medidos en el plan (`specs/006-despliegue-local/research.md` R7 y R8):
- Ninguna propiedad de Spring Boot 4.1 ni de Tomcat 11 limita el cuerpo de **cualquier** petición:
  - `server.tomcat.max-http-form-post-size` solo aplica a formularios.
  - `server.tomcat.max-swallow-size` es lo que Tomcat descarta tras una respuesta temprana.
  - Los límites de Jackson (`spring.jackson.factory.constraints.read.*`) cuentan longitud de cadenas y anidamiento, no bytes.
  - Comprobado con un prototipo: un `POST /api/v1/orders` *chunked* de 70 000 bytes recibe hoy **400** `MALFORMED_REQUEST`, no 413.
- CORS vive en Spring MVC (`CorsConfiguration` implementa `WebMvcConfigurer`), así que corre **después** de los filtros de servlet.
- El proyecto no usa Spring Security, que pondría `nosniff` por defecto.

Esto choca con dos principios de la constitución 1.3.0:
- **Principio I**: no puede haber ningún código de error fuera del contrato sin una ADR previa que lo añada. El precedente es la ADR 0008, que añadió `NOT_FOUND` y `METHOD_NOT_ALLOWED`.
- **Principio II**: `shared` tiene una lista cerrada, y "añadirle otra cosa requiere ADR".

El dueño eligió este camino (ADR antes del código) en la sesión del plan de la 006\* (spec, Clarifications).

## Decisión
1. **Contrato.** El código **`PAYLOAD_TOO_LARGE`** (HTTP 413) entra en `docs/api-contract.md` §Error único.
   - Formato único `{ code, message, traceId }`, sin `details`. El `traceId` del cuerpo coincide con `X-Trace-Id`.
   - Se responde para cualquier método y ruta (también actuator y un `GET` con cuerpo).
   - Se responde **antes** de CORS: un `Origin` no permitido con un cuerpo de más de 64 KB recibe 413, no 403.
   - Detalle en `specs/006-despliegue-local/contracts/error-413.md`.
2. **`shared.infrastructure.web` admite dos filtros de servlet técnicos.** Ninguno tiene lógica de negocio, entidades ni tablas.
   - **`SecurityHeadersFilter`**, de orden `HIGHEST_PRECEDENCE + 1`. Pone `X-Content-Type-Options: nosniff` antes de seguir la cadena, así que la llevan todas las respuestas.
   - **`RequestBodyLimitFilter`**, de orden `HIGHEST_PRECEDENCE + 2`, después de `TraceIdFilter`. Funciona así:
     - Con un `Content-Length` mayor que 65 536 responde 413 sin leer el cuerpo.
     - Si la petición llega *chunked*, lee como mucho 65 537 bytes y responde 413 al llegar al último. Si el cuerpo cabe, sigue la cadena con un *wrapper* que sirve los bytes ya leídos.
     - El 413 lo escribe el propio filtro con el `JsonMapper` de Spring y `Connection: close`, porque un `@RestControllerAdvice` no ve las excepciones de los filtros.
3. **Constitución 1.4.0 (MINOR).** La lista del principio II añade "las cabeceras de seguridad de respuesta (`SecurityHeadersFilter`) y el límite de tamaño del cuerpo de las peticiones (`RequestBodyLimitFilter`)". La ADR 0009 recibe una "Actualización" que remite a esta ADR.

4. **Con *ingress* (007\* `despliegue-azure`) los filtros se quedan** (defensa en profundidad; decisión del dueño, 2026-12-04). **Condición:** el límite de tamaño del cuerpo del *ingress* MUST ser **igual o mayor que 64 KB** (65 536 bytes). Si fuera menor, el *ingress* cortaría antes con su propia respuesta y el 413 dejaría de salir con el formato único `PAYLOAD_TOO_LARGE`. La condición está anotada en la fila 007\* de `docs/backlog.md`.

5. **`shared.infrastructure.config` admite `ProdEnvironmentConfiguration`** (review 006 #1). En el perfil `prod` comprueba al arrancar que `DB_URL`, `DB_USER` y `DB_PASSWORD` existen y no están en blanco, y si no, para el arranque con un error que nombra la variable (FR-019). Es técnica y transversal, sin lógica de negocio, entidades ni tablas, como los dos filtros. No se queda en el paquete raíz por la misma razón que los filtros (ver Alternativas). La constitución la añade a la lista del principio II en la misma versión 1.4.0.

## Alternativas consideradas
- **Propiedades de Tomcat o de Boot**: no existe ninguna que limite el cuerpo JSON ni el *chunked* (ver Contexto). Los límites de Jackson darían 400, no 413.
- **Spring Security**, que pone `nosniff` por defecto: añade una dependencia nueva solo por una cabecera. Además cambia la cadena de filtros y la configuración de CORS (principio VII, YAGNI), y no resuelve el límite de cuerpo.
- **Filtros en el paquete raíz `com.tractorstore`**: Spring Modulith lo trataría igualmente como un módulo, pero cerrado y sin declarar. Es la misma decisión peor documentada (el mismo argumento de la ADR 0009), y contradice FR-018.
- **Esperar al *ingress* de Azure (007\*)**: la demo local se quedaría sin las dos protecciones, y la 006\* las pide para la demo.
- **Envolver siempre el `InputStream` con un contador que lance al pasar el límite**:
  - La excepción saltaría dentro de Jackson y MVC la convertiría en `HttpMessageNotReadableException`, es decir, en 400.
  - Para dar 413 habría que desenvolver causas en `GlobalExceptionHandler`.
  - Las rutas que no pasan por MVC seguirían sin cubrir.
- **Un 413 con otro `code`** (por ejemplo `VALIDATION_ERROR`): también es un cambio de contrato. Además mezcla un límite de transporte con un error de validación del contenido.

## Consecuencias
- **Positivas:**
  - La demo local tiene las dos protecciones sin depender de un proxy, y las conserva cuando haya *ingress*.
  - Un único punto, antes de MVC, para todas las rutas. La memoria queda acotada a 64 KB por petición *chunked* en curso.
  - El 413 sigue el formato único de error y lleva `traceId`.
- **Negativas / deuda aceptada:**
  - El contrato tiene un código más que el front no maneja de forma específica: cualquier error lo trata igual. En el flujo normal, el front no envía cuerpos de ese tamaño (el mayor es el `OrderPayload`).
  - Un origen no permitido con un cuerpo grande recibe 413 en vez del 403 de CORS. No afecta al navegador, que tampoco expone esa respuesta a ese origen.
  - `shared` crece en tres clases (los dos filtros y `ProdEnvironmentConfiguration`) y un paquete, `shared.infrastructure.config`. Sigue limitado a lo técnico y transversal, y cualquier otra cosa sigue necesitando ADR.
  - El 413 se escribe fuera de `GlobalExceptionHandler`, así que hay **dos** sitios que serializan `ApiError`. Se acepta porque los `@RestControllerAdvice` no ven las excepciones de los filtros. Los dos usan el mismo record y el mismo `JsonMapper`.
  - **Limitación conocida (nosniff).** Las respuestas que Tomcat genera antes de la cadena de filtros no pasan por `SecurityHeadersFilter` y salen sin `nosniff` ni formato único: los 400 del conector (p. ej. `/api/v1/catalog/%zz` o `%2F` en la ruta) y el 501 de un `Transfer-Encoding` no soportado. Son páginas de Tomcat sin datos de la petición.
  - **Limitación conocida (review 006 #13).** `RequestBodyLimitFilter` solo mide el cuerpo cuando la petición declara `Content-Length` o llega *chunked*. Con HTTP/2 extremo a extremo hasta Tomcat, un cuerpo sin `content-length` no pasaría por ninguna de las dos ramas y entraría sin límite. Hoy no se puede explotar: Tomcat solo sirve HTTP/1.1 (sin `h2c`), y en la 007\* el *ingress* de ACA habla HTTP/1.1 con el contenedor. Si algún día se activa HTTP/2 en la aplicación, la rama sin longitud declarada MUST leer hasta 65 537 bytes como la *chunked*.
- **Cómo se verifica:**
  - `SecurityHeadersFilterTest` y `RequestBodyLimitFilterTest` (unitarios).
  - `RequestLimitsIT` comprueba:
    - `nosniff` en éxito (200), error (404), actuator (200) y el rechazo de CORS (403), afirmando también el status;
    - que un cuerpo de 65 536 bytes, con `Content-Length` y en *chunked*, llega entero a la validación (400 `VALIDATION_ERROR`);
    - que 65 537 bytes con `Content-Length` y en *chunked* reciben 413 `PAYLOAD_TOO_LARGE` con `X-Trace-Id` igual al `traceId`;
    - que un `GET` con 100 KB recibe 413;
    - que un `Origin` no permitido con 100 KB recibe 413;
    - que el 413 lleva `message` "Payload too large" y `Content-Type` JSON.
  - `ProdEnvironmentConfigurationTests`: cada variable de BD, ausente o en blanco, para el arranque nombrándola, y la lista coincide con los *placeholders* de `application-prod.yml`. `ProdProfileWithoutDbUrlIT` lo comprueba arrancando la aplicación entera.
  - `ModularityTests` y `HexagonalArchitectureTests` (`shared` sin dependencias ni `@Entity`).
  - La fila 413 en `docs/api-contract.md`.
  - En la 007\*: la configuración del *ingress* (Terraform) fija un límite de cuerpo ≥ 64 KB.
