# Contrato: 413 `PAYLOAD_TOO_LARGE`

Fila nueva de `docs/api-contract.md` §Error único (FR-017). **Requiere la ADR 0012** (principio I:
ningún código de error fuera del contrato sin una ADR previa; tarea T002). No cambia ninguno de los
9 endpoints.

## Cuándo

Toda petición, sea cual sea el método o la ruta (incluidos actuator y un `GET` con cuerpo), cuyo
cuerpo supere **65 536 bytes**:

- con `Content-Length` > 65 536 → se rechaza sin leer el cuerpo;
- por trozos (`Transfer-Encoding: chunked`) → se rechaza al leer el byte 65 537.

Un cuerpo de exactamente 65 536 bytes **no** se rechaza por tamaño (puede recibir otro error del
contrato, p. ej. 400, si su contenido no es válido).

## Respuesta

```http
HTTP/1.1 413
Content-Type: application/json
X-Trace-Id: 4bf92f3577b34da6a3ce929d0e0e4736
X-Content-Type-Options: nosniff
Connection: close

{"code":"PAYLOAD_TOO_LARGE","message":"Payload too large","traceId":"4bf92f3577b34da6a3ce929d0e0e4736"}
```

- Mismo formato único: `code`, `message`, `traceId`; **sin** `details`.
- `traceId` del cuerpo = cabecera `X-Trace-Id` (respeta un `X-Trace-Id` entrante válido, como el
  resto de errores).
- `Connection: close`: el servidor no lee el resto del cuerpo.

## Precedencia

- Se evalúa **antes** que Spring MVC: antes que CORS, que la validación y que los controllers.
- Con un `Origin` no permitido y un cuerpo > 64 KB, la respuesta es **413**, no el 403 de CORS.
  Sin cabeceras CORS, el navegador no expone esa respuesta a ese origen.

## Fila para `docs/api-contract.md`

| HTTP | code (ejemplos) |
|---|---|
| 413 | `PAYLOAD_TOO_LARGE` (cuerpo > 65 536 bytes, con `Content-Length` o por trozos; se responde antes de MVC y de CORS; [ADR 0012](../../../docs/adr/0012-limite-cuerpo-nosniff-payload-too-large.md)) |

## Tests que lo fijan

`RequestBodyLimitFilterTest` (unitario) y `RequestLimitsIT` (Tomcat real, envío *chunked* con
`java.net.http.HttpClient`); ver [research.md](../research.md) R7 y R9.
