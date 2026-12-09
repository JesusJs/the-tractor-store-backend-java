# Specification Quality Checklist: Carrito en servidor

**Purpose**: Validate specification completeness and quality before proceeding to planning
**Created**: 2026-12-04
**Feature**: [spec.md](../spec.md)

## Content Quality

- [x] No implementation details (languages, frameworks, APIs)
- [x] Focused on user value and business needs
- [x] Written for non-technical stakeholders
- [x] All mandatory sections completed

## Requirement Completeness

- [x] No [NEEDS CLARIFICATION] markers remain
- [x] Requirements are testable and unambiguous
- [x] Success criteria are measurable
- [x] Success criteria are technology-agnostic (no implementation details)
- [x] All acceptance scenarios are defined
- [x] Edge cases are identified
- [x] Scope is clearly bounded
- [x] Dependencies and assumptions identified

## Feature Readiness

- [x] All functional requirements have clear acceptance criteria
- [x] User scenarios cover primary flows
- [x] Feature meets measurable outcomes defined in Success Criteria
- [x] No implementation details leak into specification

## Notes

- Validado en una iteración (2026-12-04).
- Como en las specs 002 y 004\*, la spec nombra rutas HTTP, códigos de error y campos JSON porque
  **son el contrato** con el front (constitución I), no detalles de implementación. No nombra
  lenguaje, framework, librerías ni sentencias SQL: el `INSERT … ON CONFLICT` del prompt, la
  ubicación de la regla del IVA y la forma de la tabla `cart_item` se dejan para `/speckit-plan`.
- Sin `[NEEDS CLARIFICATION]`: D1–D10 (aprobadas el 2026-12-04) resuelven alcance, errores y
  límites. Supuestos propios añadidos (aceptados el 2026-12-04 y registrados en Clarifications; el
  segundo, condicionado a lo que responda hoy `POST /orders`):
  - Una línea guardada cuyo SKU ya no está en el catálogo se omite al leer (no se borra).
  - Un SKU del catálogo sin fila de stock se trata como stock 0 (409 `OUT_OF_STOCK`).
  - Campos extra del cuerpo de `POST /cart/items` (`quantity`, `price`) se ignoran.
  - Sumar unidades a una línea existente no cambia su posición en `items`.
