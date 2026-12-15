# Sak (backend)

Saksbehandler-app for grunn- og hjelpestønad.

Denne appen er én av tre i monorepoet — se [rot-README](../../README.md) for oversikt.
**Alle kommandoer under kjøres fra `apps/sak`.**

## Opphav og referanser

`apps/sak` er forket fra [navikt/gjenlevende-bs-sak](https://github.com/navikt/gjenlevende-bs-sak), og bruker
[navikt/familie-ef-sak](https://github.com/navikt/familie-ef-sak) og
[navikt/familie-ba-sak](https://github.com/navikt/familie-ba-sak) som referanser. Vi velger det vi mener er best
fra hver. EF skal eie løsningen, så kode som ligner EF er et pluss, men kodekvalitet og arkitektur veier tyngst.

Se [konsistensavstemming og forskjeller fra BA](../../docs/konsistensavstemming.md) for task-flyten,
datagrunnlaget og koordineringen av batcher.

## Forutsetninger

- **Colima** må være installert og kjøre
- **IntelliJ IDEA** (anbefalt)

---

## Lokal kjøring

Applikasjonen kjøres lokalt med mock-profilen, som krever **ingen secrets** og fungerer fullt offline.

#### 1. Start mock-miljøet
```bash
cd apps/sak
./start-mock.sh
```
Dette starter følgende Docker-containere:
- PostgreSQL (persistent database)
- mock-oauth2-server (for token-validering)
- WireMock (mocker eksterne tjenester)

#### 2. Kjør applikasjonen
Kjør **ApplicationLocalMock** fra IntelliJ (ingen miljøvariabel-konfigurasjon nødvendig).

#### 3. Test med bruker-token

Frontendens lokale Authorization Code Flow fullføres automatisk mot mock-serveren. For manuell testing kan du fortsatt åpne http://localhost:8089/default/debugger. Mock-serveren konfigurerer tokenet med `NAVident` og saksbehandlergruppen.

#### 4. Stopp tjenestene
```bash
docker compose --profile mock down      # Behold data
docker compose --profile mock down -v   # Slett data
```

---

## Database

**Persistent PostgreSQL**-database via Docker-volume.
- Data overlever omstart av applikasjonen
- Slett data: `docker compose --profile mock down -v`
- Se data i Docker Desktop under "grunn-og-hjelpestonad"-gruppen

---

## Swagger

**Mock-profil (lokalt):**
- http://localhost:8082/swagger-ui/index.html
- Hent token og lim inn i "Authorize"

**Ingress (deployed):**
- https://grunn-og-hjelpestonad-backend.intern.dev.nav.no/swagger-ui/index.html
- Trykk "Authorize" og logg inn med Azure AD (la `client_secret` stå tom)

## Observability

Actuator eksponerer liveness og readiness på `/internal/health/liveness` og
`/internal/health/readiness`. Prometheus-metrikker er tilgjengelige på
`/internal/prometheus` og inkluderer Spring Boot-, JVM-, database- og Kafka-metrikker.

`TraceIdFilter` og `KafkaListenerTraceIdAdvisor` legger den aktive OpenTelemetry-spanens trace-ID i MDC som
`trace_id`, slik at logger, klientkall og tasks (`metadata.traceId`) bruker samme ID.
Uten gyldig span brukes en UUID for loggkorrelasjon, ikke Tempo-sporing.

## Prosessering i efterlatte-verktoy (kun dev)

Tasks i dev finnes i [efterlatte-verktoy](https://efterlatte-verktoy.intern.dev.nav.no),
der du kan se status og historikk, rekjøre, avbryte og registrere avvik. Tilgang krever
innlogging som Nav-ansatt med `NAVident` og rollen `PROSESSERING` fra `Rolle.kt`;
maskintoken avvises. Rollen er knyttet til gruppen
`bbda72af-39ba-48bc-992b-341161bf21f1` (`efterlatte-prosessering`).
API-et finnes også i `local-mock` på `http://localhost:8082/api/prosessering/task`
med samme tilgangskrav. Mock-innloggingen gir brukertoken med prosesseringsgruppen.
Start mock-oauth2-serveren på nytt etter endringer i `docker-compose.yml`.
API-et er alltid aktivert og er ikke profilavgrenset. Rolle- og tokenkravene gjelder
for alle kall. Verktøytilkobling er kun satt opp for dev og lokal mock.
Gruppen må fortsatt være med i `claims.groups` i Nais-oppsettet.
