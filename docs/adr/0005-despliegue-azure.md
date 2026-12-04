# 0005 — Despliegue en Azure Container Apps con Terraform y GitHub Actions (OIDC)

- Estado: aceptada
- Fecha: 2026-11-12

## Contexto
Objetivo personal: rol DevOps/Cloud en Azure. La guía (C5) sugiere Fly.io/Render, y menciona Azure como opción natural en contexto empresarial.

## Decisión
- Imagen Docker multi-stage → Azure Container Registry.
- Azure Container Apps (escala a 0–1 réplicas) + Azure Database for PostgreSQL Flexible Server (SKU burstable más pequeño) + Log Analytics.
- Infraestructura en Terraform (`infra/`), estado remoto en Storage Account.
- GitHub Actions se autentica con **OIDC** (federated credential), sin secretos de larga duración. Credenciales de BD como secret de Container Apps.

## Alternativas consideradas
- App Service: válido, pero Container Apps es más cercano al trabajo con contenedores.
- AKS: excesivo para un monolito.

## Consecuencias
- Positivas: práctica real de IaC y CI/CD en Azure; URL HTTPS gratis.
- Negativas: coste de PostgreSQL Flexible (apagar o destruir tras la demo); arranque en frío si escala a 0.
- Verificación: smoke test `GET /actuator/health` tras cada deploy.

## Actualización 2026-12-04 (constitución 1.4.1, review 006 #7)
La Gobernanza de la constitución exige que **toda** enmienda, también un PATCH, quede registrada con una ADR. Esta sección registra la 1.4.1, que solo cambia fechas, sin cambio de alcance: la presentación y el cierre del principio VII pasan del 2026-12-03 al **2026-12-10**.
- **Origen.** Es una replanificación del autor del 2026-12-04, consecuencia del plan B de esta ADR. Las fechas propuestas siguen sujetas a confirmación con el mentor, que no ha fijado ninguna.
- **Decisiones del mentor en las que se apoya:**
  - [Issue #8](https://github.com/JesusJs/the-tractor-store-backend-java/issues/8#issuecomment-7393819600): el plan B (Docker + compose, demo local) basta por ahora y cuenta para B12. La URL pública (C5) solo se consigue con un proveedor como Azure, y es requisito del «Aprobado». El despliegue en Azure Container Apps de esta ADR pasa a la spec 007\* `despliegue-azure`, sin fecha comprometida. La 006\* `despliegue-local` es la demo de la presentación.
  - [Issue #7](https://github.com/JesusJs/the-tractor-store-backend-java/issues/7#issuecomment-7393819217): la 005\* `carrito-servidor` es solo backend. Su fecha pasa al 2026-12-08, también sujeta a confirmación.
- **Dónde se aplica:** la constitución 1.4.1 (principio VII), `CLAUDE.md` y `docs/backlog.md`.
