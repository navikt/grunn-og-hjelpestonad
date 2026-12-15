# grunn-og-hjelpestonad-backend

Monorepo for saksbehandling av **grunn- og hjelpestønad**.

> [!NOTE]
> Koden er flyttet fra [navikt/grunn-og-hjelpestonad](https://github.com/navikt/grunn-og-hjelpestonad) med en clean-slate tilnærming.

## Innhold

| App | Katalog | Teknologi | Nais-app | Cluster |
|-----|---------|-----------|----------|---------|
| **Sak** (backend) | [`apps/sak`](apps/sak) | Kotlin / Spring Boot / Maven / PostgreSQL | `grunn-og-hjelpestonad` | `dev-gcp` |
| **Frontend** | [`apps/frontend`](apps/frontend) | TypeScript / React Router 8 / Express / Node | `grunn-og-hjelpestonad-frontend` | `dev-gcp` |
| **Infotrygd** | [`apps/infotrygd`](apps/infotrygd) | Kotlin / Spring Boot / Maven / Oracle | `grunn-og-hjelpestonad-infotrygd` | `dev-fss` |

Appene er selvstendige og har hver sin build- og deploy-pipeline. Det finnes ingen felles
parent-pom eller workspace — hver app bygges fra sin egen katalog.

```
.
├── .github/
│   ├── dependabot.yml            # Samlet Dependabot for alle tre appene
│   └── workflows/                # Én build- og én deploy-workflow per app
└── apps/
    ├── sak/                      # Backend
    ├── frontend/                 # Saksbehandlerflate
    └── infotrygd/                # Integrasjon mot Infotrygd (dev-fss)
```

## Installer fnr-guard-hooken

Hver utvikler må installere hooken i sin egen klone. Den stopper commits med gyldige
fødselsnumre og D-numre. Se [oppsett av GitHub Packages](apps/frontend/README.md)
for tilgang til pakken.

Kjør fra repo-roten:

```sh
npm install --global @navikt/fnr-guard
fnr-guard install
fnr-guard status
```

## Installer verktøy med mise

[mise](https://mise.jdx.dev) installerer Java, Maven, Node og pnpm i versjonene som står i
[`mise.toml`](mise.toml), og kjører oppgaver for alle appene fra rota.

1. Installer mise:

   ```sh
   brew install mise
   ```

2. Godkjenn konfigurasjonen og installer verktøyene. Kjør fra repo-roten:

   ```sh
   mise trust
   mise install
   ```

   mise kjører ikke en ny eller endret `mise.toml` før du har kjørt `mise trust`.

3. Sett `GITHUB_USERNAME` og `GITHUB_TOKEN` i shellet. Maven-byggene trenger dem for å
   hente `no.nav`-pakker fra GitHub Packages. Tokenet må ha `read:packages`.

4. Sjekk at alt virker:

   ```sh
   mise tasks          # viser alle oppgavene
   mise run verify     # bygger og tester alle appene
   ```

`mise run` bruker alltid versjonene fra `mise.toml`. Kjører du `mvn`, `node` eller `pnpm`
direkte, bruker du versjonene som er installert på maskinen. Vil du at de også skal følge
`mise.toml` når du står i repoet, kan du aktivere mise i shellet:

```sh
echo 'eval "$(mise activate zsh)"' >> ~/.zshrc
```

IntelliJ bruker ikke mise automatisk. Velg JDK-en som `mise where java` peker på, som
SDK for prosjektet.

### Oppgaver

| Kommando | Hva den gjør |
|----------|--------------|
| `mise run verify` | Bygger og tester alle appene. Mottak kan bygges parallelt med de andre. |
| `mise run --force verify` | Bygger og tester alle appene på nytt, også mottak. `--force` gjelder alle deloppgavene, også dem mise ellers ville hoppet over. |
| `mise run sak:dev` | Starter mock-miljøet og kjører sak lokalt på http://localhost:8082, som `ApplicationLocalMock` i IntelliJ |
| `mise run sak:mock` | Starter PostgreSQL, mock-oauth2-server og WireMock |
| `mise run sak:mock:stopp` | Stopper mock-miljøet og beholder dataene |
| `mise run sak:mock:nullstill` | Sletter den lokale databasen og starter mock-miljøet på nytt |
| `mise run sak:verify` | `mvn clean verify` for sak |
| `mise run sak:format` | Formaterer Kotlin-koden i sak med ktlint |
| `mise run infotrygd:dev` | Kjører infotrygd lokalt på http://localhost:8083 med profilen `test` og en tom database |
| `mise run infotrygd:verify` | `mvn clean verify` for infotrygd |
| `mise run infotrygd:format` | Formaterer Kotlin-koden i infotrygd med ktlint |
| `mise run mottak:verify` | `mvn clean verify` for mottak, med innebygd Kafka i testen |
| `mise run frontend:env` | Lager `.env` for frontend mot lokal mock-oauth2-server |
| `mise run frontend:dev` | Installerer avhengigheter og starter frontend på http://localhost:8080 |
| `mise run frontend:verify` | Genererer API-klienten, og kjører så lint, typesjekk, tester og bygg for frontend |
| `mise run frontend:api` | Genererer API-klienten fra sak. Kjører ikke sak på port 8082, starter den sak midlertidig og stopper den igjen etterpå. |

Kjører sak allerede, i IntelliJ eller med `mise run sak:dev`, bruker `frontend:api` den og lar
den kjøre videre. Er det `frontend:api` som starter sak, tar første kjøring 30–60 sekunder.
Oppsettet bruker [daemons](https://mise.jdx.dev/daemons.html), som er eksperimentelt i mise.

## Kom i gang

Med mise kan du kjøre oppgavene over fra rota. Uten mise kjøres kommandoene under **fra
app-katalogen**.

### Sak (backend)

```bash
cd apps/sak
./start-mock.sh          # Docker: PostgreSQL, mock-oauth2-server, WireMock
```

Kjør deretter `ApplicationLocalMock` fra IntelliJ. Se [apps/sak/README.md](apps/sak/README.md)
for Swagger og databasehåndtering.

### Frontend

```bash
cd apps/frontend
nvm install
nvm use
npm install --global pnpm@11.28.11
pnpm install --frozen-lockfile
sh hent-og-lagre-miljovariabler.sh   # Krever pålogget naisdevice
pnpm run dev                       # http://localhost:8080
```

Se [apps/frontend/README.md](apps/frontend/README.md) for oppsett av `@navikt`-pakker fra
GitHub Package Registry og hvordan du peker frontend mot lokal backend.

### Infotrygd

```bash
cd apps/infotrygd
mvn verify --settings .m2/maven-settings.xml
```

Se [apps/infotrygd/README.md](apps/infotrygd/README.md).

## Bygg og deploy

Workflowene er sti-filtrerte, så en endring i én app trigger kun den appens pipeline.

| Workflow | Trigger |
|----------|---------|
| `sak-build.yaml` | PR som endrer `apps/sak/**` |
| `sak-deploy-dev.yaml` | Push til `main` som endrer `apps/sak/**` |
| `sak-deploy-topics.yaml` | Manuell (`workflow_dispatch`) |
| `frontend-build.yaml` | PR som endrer `apps/frontend/**` |
| `frontend-deploy-dev.yaml` | Push til `main` som endrer `apps/frontend/**` |
| `infotrygd-build.yaml` | PR som endrer `apps/infotrygd/**` |
| `infotrygd-deploy-dev.yaml` | Push til `main` som endrer `apps/infotrygd/**` |
| `mottak-build.yaml` | PR som endrer `apps/mottak/**` |
| `mottak-deploy-dev.yaml` | Push til `main` som endrer `apps/mottak/**` eller deployworkflowen. Kan også kjøres manuelt. |
| `codeql.yml` | Push/PR mot `main` og ukentlig |

Docker-images bygges med `nais/docker-build-push` og skilles med `image_suffix`:

| App | Image |
|-----|-------|
| Sak | `.../etterlatte/grunn-og-hjelpestonad` |
| Frontend | `.../etterlatte/grunn-og-hjelpestonad-frontend` |
| Infotrygd | `.../etterlatte/grunn-og-hjelpestonad-infotrygd` |

## Avhengigheter

Dependabot er konfigurert i [`.github/dependabot.yml`](.github/dependabot.yml) med ett
oppdateringssett per app. PR-er merkes med `sak`, `frontend` eller `infotrygd` slik at det
er tydelig hvilken app som berøres.

| Økosystem | Katalog | Gruppering |
|-----------|---------|------------|
| maven | `/apps/sak` | Spring Boot, Kotlin, no.nav, test, logging, øvrige |
| maven | `/apps/infotrygd` | Alle i én gruppe |
| npm | `/apps/frontend` | Minor+patch i én gruppe, major i én gruppe |
| github-actions | `/` | Minor+patch i én gruppe, major i én gruppe |

Alle kjører ukentlig mandag kl. 06:00 (Europe/Oslo) med fem dagers cooldown.
npm-oppdateringer henter `@navikt`-pakker via `READER_TOKEN`.

## Tilgang for saksbehandler i dev

Det kreves at saksbehandler du bruker har tilgang til enhet saksbehandleren er tilknyttet. For utviklere blir dette:

```text
2970
```

Administrering av saksbehandlere i dev gjøres i [IDA](https://ida.intern.nav.no). Logg inn med din NAV-ident.

## Feillogging i Kotlin-tjenestene

Sak og infotrygd skiller mellom vanlig logg (stdout, videresendt til Loki/Elastic)
og Team Logs (tilgangsbegrenset logg i teamets GCP-prosjekt).

Mønsteret følger [familie-ef-sak](https://github.com/navikt/familie-ef-sak):
vanlige logger går til både stdout og Team Logs, mens loggeren `secureLogger`
har `additivity="false"` og bare skriver til Team Logs.

Ved feil skrives en melding uten sensitive opplysninger i vanlig logg og feildetaljene med exception
til `secureLogger`:

```kotlin
private val logger = LoggerFactory.getLogger(javaClass)
private val secureLogger = LoggerFactory.getLogger("secureLogger")

logger.warn("Kall til ekstern tjeneste feilet")
secureLogger.warn("Kall til ekstern tjeneste feilet", e)
```

Exception-handlerne bruker samme mønster for håndterte og uventede feil.
Behold `cause` når en exception pakkes inn, og send exceptionen som siste
loggargument, slik at stacktrace og årsakskjede kommer med.
Springs `DefaultHandlerExceptionResolver` logger detaljer om ugyldige requests,
inkludert inputverdier. Denne loggeren skriver derfor bare til Team Logs;
HTTP-feilene beholder Springs standardhåndtering.

Det er ingen automatisk maskering: ikke skriv exception-meldinger, responsbodyer,
personopplysninger eller stacktrace til vanlig logger. Ikke logg tokens, passord
eller andre hemmeligheter, heller ikke i Team Logs.
MDC deles mellom loggerne og må heller ikke inneholde sensitive opplysninger.

Oppsettet ligger i `logback-spring.xml` i hver tjeneste. Testkonfigurasjonen
`logback-test.xml` bruker konsoll for lokal feilsøking. Endringene må deployes
før de gjelder i preprod; lokal testing verifiserer ikke levering til GCP.

## Lisens

[MIT](LICENSE)
