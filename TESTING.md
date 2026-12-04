# Pruebas y calidad

## Tipos de test y comandos

| Tipo | Nombre | Plugin | Comando |
|---|---|---|---|
| Unitarios + arquitectura (`ModularityTests`, ArchUnit) | `*Test`, `*Tests` | surefire | `./mvnw test` |
| Integración con PostgreSQL real (Testcontainers, nunca H2) | `*IT` | failsafe | `./mvnw verify` (necesita Docker) |

Cobertura agregada en local, sin SonarCloud: `./mvnw clean verify` → `target/site/jacoco/index.html`.
Surefire y failsafe escriben en un único `target/jacoco.exec` (`append=true`), así que el informe suma
unitarios e integración. Si configuras `argLine` en surefire/failsafe, empieza por `@{argLine}` o se
pierde el agente de JaCoCo. Como `append=true` suma también las ejecuciones locales anteriores,
haz siempre `clean` antes de mirar el informe: sin él, datos de clases ya cambiadas inflan o falsean la
cobertura (JaCoCo avisa de *execution data mismatch*). En CI no pasa porque el runner empieza limpio.

## Exclusiones de cobertura

Definidas en `pom.xml` (`sonar.coverage.exclusions` y los `<excludes>` de las ejecuciones `report` y
`check` de JaCoCo); las tres listas se mantienen sincronizadas. Ninguna toca `domain/`, `application/` ni los adaptadores con lógica.

| Qué | Patrón Sonar | Patrón JaCoCo | Por qué |
|---|---|---|---|
| DTOs HTTP | `**/infrastructure/web/dto/**` | `**/infrastructure/web/dto/**` | records sin lógica |
| Cuerpo de error | `**/shared/infrastructure/web/ApiError.java` | `**/shared/infrastructure/web/ApiError.class` | record sin lógica |
| Arranque | `**/TractorStoreApplication.java` | `**/TractorStoreApplication.class` | solo `main` |
| Migraciones | `src/main/resources/db/migration/**` (también fuera de duplicación) | n/a (JaCoCo no mide SQL) | SQL repetitivo por naturaleza |

`CorsConfiguration`, `CorsProperties`, las entidades JPA, los paquetes `api` (contratos y eventos entre
módulos) y `infrastructure/config` **no** se excluyen: la configuración de CORS tiene lógica de seguridad
y la cubre `CorsIT`, y un record de `api` con constructor compacto también tiene lógica. Una exclusión
nueva exige justificación en esta tabla y revisión en el PR que crea el código excluido.

## Umbral global (JaCoCo, en el build)

`./mvnw verify` falla si la cobertura **global** de líneas baja del **80 %** (guía C1): ejecución
`check` de JaCoCo, regla `BUNDLE`/`LINE`/`COVEREDRATIO` ≥ 0,80, con las mismas exclusiones que el
informe. Complementa al Quality Gate, que solo mira el código nuevo y no evalúa cambios de menos de 20
líneas ([ADR 0010](docs/adr/0010-sonarcloud-en-alcance-sonar-way.md)).

## Quality Gate (Sonar way, sobre código nuevo)

Cobertura ≥ 80 %, duplicación ≤ 3 %, rating A en fiabilidad, seguridad y mantenibilidad (0 bugs y 0
vulnerabilidades nuevos) y 100 % de hotspots revisados. El plan gratuito no permite el 85 % pedido
([ADR 0010](docs/adr/0010-sonarcloud-en-alcance-sonar-way.md)).

- **Regla de < 20 líneas**: si el código nuevo tiene menos de 20 líneas, cobertura y duplicación no se
  evalúan. Un PR solo de documentación o de ficheros excluidos pasa.
- El paso **Quality analysis** del job `build` solo corre si todas las suites pasan. El check
  obligatorio es `SonarCloud Code Analysis` ([ruleset](docs/github/ruleset-main.json)).

## Código nuevo y línea base

- En un PR, código nuevo es su diff contra `main`; eso es lo que bloquea el merge.
- En `main`, *New Code* = "Previous version". Como la versión Maven no cambia (`0.0.1-SNAPSHOT`), la línea
  base es el primer análisis de `main`: el código de 001 y 002 no tiene que llegar al 80 %. El estado de
  `main` es informativo.
- Cómo comprobarlo: SonarCloud → proyecto → *Administration → New Code* (o *Project Settings → New
  Code*) debe mostrar "Previous version".

## Revisar un PR

La app de SonarCloud deja en la conversación del PR un resumen con el estado del gate y las métricas de
código nuevo; su enlace abre el detalle (issues con fichero y línea) sin cuenta, porque el proyecto es
público. Solo `JesusJs` marca un hotspot como *Safe* o un issue como *False Positive*/*Won't Fix*, y por
cada marca comenta en el PR con enlace y justificación, que Oscar (único revisor y code owner) valida antes de aprobar. No se
desactivan reglas globalmente sin documentarlo aquí.

## Abrir un PR

- El PR se crea como **draft** al crearlo (`/pr`), sin revisor. El CI (job `build`, que incluye
  gitleaks y *Quality analysis*) y el check `SonarCloud Code Analysis` solo corren en `pull_request` y
  `push` contra `main`: un push a una rama sin PR no ejecuta nada (review del PR #3, punto 5).
- Pasa a *ready for review*, y entonces se añade a Oscar como revisor, solo si (a) la `/review-spec` del
  PR está cerrada en `specs/NNN-*/review.md`, (b) `gh pr checks` está en verde y (c) el dueño lo
  confirma explícitamente (review del PR #9, R04/R05/R07).

## Acciones de CI fijadas por SHA

- Cada `uses:` de `.github/workflows/*.yml` se fija por el SHA completo del commit, con el tag como
  comentario: `uses: actions/checkout@<sha40> # v7.0.1` (issue #10, C10). Un tag se puede mover; un SHA
  no. Comprobación: `grep -nE 'uses: [^ ]+@v[0-9]' .github/workflows/*.yml` no devuelve nada.
- Las actualizaciones las propone **Dependabot** (`.github/dependabot.yml`): cada semana abre un PR para
  `github-actions` (cambia el SHA y el comentario a la vez) y otro para `maven`; las subidas *minor* y
  *patch* van agrupadas en un solo PR por ecosistema y las *major* en PRs separados. Espera (`cooldown`)
  de 7 días desde la publicación de cada versión, para dar margen a que una versión comprometida se
  detecte y se retire; no aplica a las actualizaciones de seguridad.
- **Hoy los PR de Dependabot no pasan el análisis**: no reciben los secretos de Actions sino los de
  Dependabot (*Settings → Secrets and variables → Dependabot*), y `SONAR_TOKEN` **no** se guarda ahí porque
  es un token personal y el CI de esos PR ejecuta código nuevo sin revisar (review del PR #14). Sin él,
  *Quality analysis* falla y el check `SonarCloud Code Analysis` no aparece: el PR queda en rojo y no se
  fusiona. Mientras tanto, cada actualización se revisa y se aplica **a mano en una rama propia**, con su PR
  normal. Salida: el token del usuario técnico de la fila 010, que sí podrá ir a Dependabot.
- Una subida *major* de algo de la lista de versiones de la constitución (§Restricciones técnicas) necesita ADR antes de
  fusionarse, aunque la proponga Dependabot.
- Para fijar a mano una acción nueva, resuelve el SHA del último *patch* del major:
  `gh api repos/<owner>/<repo>/git/ref/tags/<tag> --jq '.object'`; si `type` es `tag` (tag anotado),
  sigue con `gh api repos/<owner>/<repo>/git/tags/<sha> --jq '.object'` hasta llegar a un `commit`.

## Operación de `SONAR_TOKEN`

- Token actual: `ci-tractor-store-backend-java-2026-12`, **token personal** de `JesusJs` (*My Account →
  Access tokens → Personal Tokens*), creado el 2026-12-03. Lleva **todos los permisos de ese usuario en
  cualquier organización de SonarCloud de la que sea miembro**, no solo en `jesusjs`. **Caduca el
  2027-01-02**. Guardado **solo** como secreto `SONAR_TOKEN` de Actions (no de Dependabot, ver §Acciones de
  CI fijadas por SHA); los tokens anteriores están revocados.
- Transición documentada (R06): rotación urgente por exposición del token anterior. La salida es un
  **usuario técnico** (cuenta aparte, miembro de `jesusjs`, con *Execute Analysis* solo en este proyecto, sin
  permisos de administración), cuyo token sustituye al personal en Actions y se añade a Dependabot, antes
  del **2026-12-26** (fila 010 del backlog, FR-015; issue #15 `mentor-condition`, prioridad
  alta). El *Scoped Organization Token* queda descartado: solo existe en los planes Team y Enterprise
  ([documentación](https://docs.sonarsource.com/sonarqube-cloud/administering-sonarcloud/managing-organization/scoped-organization-tokens))
  y `jesusjs` está en el plan gratuito (`docs/requisitos.md`).
- Rotación: crea el token nuevo con caducidad (anota la fecha aquí); después `gh secret set SONAR_TOKEN`
  (pide el valor por consola, nunca en la línea de comandos ni en un chat) y revoca el anterior. El secreto
  de Dependabot se guarda aparte con `gh secret set SONAR_TOKEN --app dependabot`, **solo** con el token del
  usuario técnico, nunca con uno personal. Un token personal solo se admite como transición documentada aquí,
  con su motivo y su fecha (review del PR #9, R06). Nunca se escribe el valor en el repo, en `-D` ni en logs.
- Token caducado, inválido o ausente → **Quality analysis** rojo (403) y merge bloqueado: rótalo.
- SonarCloud caído → el dueño comenta la causa en el PR y **espera la aprobación explícita de Oscar en el
  PR** antes de tocar nada; con ella quita temporalmente el check del ruleset, fusiona y lo restaura (`docs/github/ruleset-main.json` sigue reflejando el estado normal). Después comprueba que
  el ruleset activo vuelve a coincidir con el JSON:
  `diff <(gh api repos/JesusJs/the-tractor-store-backend-java/rulesets/<id> | jq -S '{bypass_actors,rules,enforcement,conditions}') <(jq -S '{bypass_actors,rules,enforcement,conditions}' docs/github/ruleset-main.json)`
  debe salir vacío (el `<id>` sale de `gh api repos/JesusJs/the-tractor-store-backend-java/rulesets`). `bypass_actors` solo lo
  devuelve la API a un admin del repositorio: ejecútalo con la cuenta del dueño; con otra sale `null` y aparece como diferencia.
- PRs desde forks no reciben el secreto y quedan bloqueados (aceptado: no hay contribuciones externas).
