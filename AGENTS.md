# Navngiving (alle apper)
Tilbakemeldingen fra PR-er er at variabelnavn ofte er for korte og forklarer for lite. Velg det lange, beskrivende navnet framfor det korte. Koden skal kunne leses uten at man må slå opp typen eller gå tilbake for å se hvor verdien kom fra.
- En variabel som holder svaret fra en metode, heter som typen den holder: `val iverksettingsresultat = …` når metoden returnerer `Iverksettingsresultat`, ikke `resultat`, `res` eller `r`.
- Ta med det som skiller verdien fra lignende verdier i samme kode: `andelerTilkjentYtelse` og `utbetalingsandelerForrigeBehandling`, ikke `andeler` og `forrigeAndeler`. `lagretOppdrag`, ikke `lagret`.
- Det samme gjelder parametre, felt og boolske egenskaper: `harEndringFraForrigeBehandling`, ikke `harEndring`.
- Bruk samme etablerte domenenavn for en verdi så lenge den har samme betydning. Når du skriver eller gjennomgår kode, følg verdien fra kalleren til mottakeren og sjekk navnet også i SQL-parametre og tester. Bruk for eksempel `avstemmingstidspunkt` også når spørringen bruker tidspunktet som øvre grense for `opprettet_tid`.
- Ikke forkort ord. Unntaket er vanlige forkortelser i domenet, som `fnr` og `id`.
- Filnavnet skal samsvare med klassenavnet, med mindre noe annet er spesifisert. Når du gir en klasse nytt navn, gi også filen nytt navn. Klassenavnet til en Task med tilhørende Data klasse skal alltid hete det samme som task-klassen, men med Data som postfix med mindre noe annet blir spesifisert.

# Lesbarhet
- Når ansvaret til en funksjon endres, kontroller også filnavn, testklasse, testnavn og kommentarer. De skal beskrive dagens oppførsel.
- Bruk navngitte argumenter når flere parametre av samme type har ulike roller, særlig i testoppsett.
- Bruk strenginterpolering i Kotlin-loggmeldinger, for eksempel `logger.info("Behandler batchnummer=$batchnummer")`, fremfor plassholdere med separate argumenter som `logger.info("Behandler batchnummer={}", batchnummer)`. Hold verdien ved teksten den tilhører, slik at loggkallet er lettere å lese.

# Scope og ansvar
- Les oppgavens avgrensning og relevante ADR-er før implementering. Legg bare til logikk, parametre og tester som oppgaven trenger. Ikke implementer deler av fremtidige flyter «for sikkerhets skyld».
- Marker ustøttede flyter tydelig når eksisterende kode må håndtere dem. I Kotlin kan `NotImplementedError("<flyt> er ikke implementert")` brukes. Ikke bygg nye forgreninger kun for dette, og test at avvisningen skjer før sideeffekter. Bruk vanlig feilhåndtering for ugyldig input og systemfeil.
- Undersøk hva tidligere steg allerede garanterer før du legger til validering. Unngå å kontrollere de samme dataene flere ganger uten et nytt ansvar eller en ny tillitsgrense. Behold nødvendig tilgangskontroll og validering av ekstern input.
- Les implementasjonen og kontrakten til kode du bygger på. Ikke anta hva en metode returnerer ut fra navnet alene. Gjenbruk beregnede resultater fremfor å utlede dem på nytt fra rådata.
- La hvert ansvar ha ett sted i flyten. Gjenbruk eksisterende håndtering av nye forsøk, status og ferdigstilling fremfor å duplisere den i kallende kode.
- Skill mellom faglig resultat og teknisk effekt. Følg etablerte domenebegreper og mønstre, og avklar betydningen før du endrer hvordan de brukes.
- Skill brukerfeil fra brudd på systemets garantier. Systemfeil skal logges for utviklerne og håndteres som systemfeil, ikke presenteres som noe brukeren må rette i grunnlaget.

# Verifisering
- Ved kontraktendringer: sjekk riktig mottakerrepo og den konkrete kontraktversjonen. For Oppdrag er mottakeren `navikt/familie-oppdrag-backend`, ikke `navikt/familie-oppdrag`.
- Etter merge fra hovedbranchen: kontroller at nye Flyway-migrasjoner har unike versjonsnumre, og kjør et rent bygg med relevante tester.

# Frontend
(`apps/frontend`): React 19 + React Router 8 (framework mode med `ssr: false`, Express-server for API-proxy og statiske filer) i TypeScript, med Aksel (`@navikt/ds-react` 8) som designsystem, React Compiler slått på i `vite.config.ts` og API-klient generert fra backendens OpenAPI med `@hey-api/openapi-ts` (`pnpm run generate:api`). Bruk pnpm-versjonen i `packageManager` og `pnpm install --frozen-lockfile`.
- Bruk aksel-builder skill når du skal jobbe med aksel-komponenter i frontend. For eksmpel når du lager skjemaer.
- `pnpm run typecheck` feiler med `EPERM ... open '.env'` fordi `.env` er blokkert av content exclusion. Kjør `pnpm exec tsc` direkte i stedet.

# Backend
(`apps/sak`): Kotlin 2.4 på Java 25 med Spring Boot 4 (web, security/OAuth2, Data JDBC), PostgreSQL med Flyway-migrasjoner, springdoc-openapi for API-spesifikasjonen, og bygg med Maven.
- Foretrekk `LocalDateTime` fremfor `Instant` for lokale tidspunkter i applikasjonskoden. Bruk `Instant` når tidspunktet må være entydig på tvers av tidssoner eller en kontrakt krever det. Konverter ved grensen der typen trengs, og angi tidssonen eksplisitt.
- Bruk alltid `TIMESTAMP` uten eksplisitt presisjon i SQL, aldri `TIMESTAMP(3)`. Dette gjelder alle appene i repoet.
- Kall lokal backend (profil `local-mock`, port 8082) med token fra mock-oauth2 i én pipeline. Lagring av tokenet i fil via `curl -o` virker ikke i sandboxen: `curl -s -X POST http://localhost:8089/default/token -d "grant_type=client_credentials&code=x&client_id=mock-client-id&client_secret=s&scope=default" | jq -r '"Authorization: Bearer " + .access_token' | curl -s -i -H @- http://localhost:8082/api/<sti>`.
- Deterministisk logikk (regler, utledning, rangering) skrives som rene funksjoner uten Spring, og servicen henter, kaller og lagrer. Se [ADR-0008](docs/adr/ADR-0008-deterministisk-logikk-utenfor-spring.md) for når koden skal flyttes ut, og bruk `UgyldigInput`, ikke `Feil`, i ren kode.
- Ikke dekonstruer klasser (`val (a, b) = objekt`). Les feltene med navn (`objekt.a`). Dekonstruering bruker rekkefølgen på feltene, så hvis noen bytter om to felt av samme type, kompilerer koden fortsatt, men verdiene byttes uten at noen merker det.
- I nye Flyway-migrasjoner: bruk `TEXT`, ikke `VARCHAR` eller `VARCHAR(n)`, og `TIMESTAMP` uten presisjon, ikke `TIMESTAMP(3)`. Lengdekrav hører hjemme i valideringen, ikke i kolonnetypen. `TIMESTAMP(3)` runder av mikrosekundene i `LocalDateTime`, så verdien som leses tilbake er ikke lik den som ble lagret. Eldre migrasjoner bruker de gamle typene. Ikke endre dem.
- Les lokal database med `rtk docker exec grunn-og-hjelpestonad-postgres-1 psql -U postgres -d grunn-og-hjelpestonad -c "<sql>"`.

# Infotrygd
(`apps/infotrygd`): Forket fra `navikt/familie-ef-infotrygd-replika` (EF-appen). Som EF-appen leser den Infotrygd-tabeller som er replikert fra Exodus til Postgres, ikke Oracle direkte. Samme stack som `apps/sak`.
- Les [`apps/infotrygd/README.md`](apps/infotrygd/README.md) før du endrer spørringer. Den beskriver tabellene, fnr- og datoformatene og hvordan `/perioder` avviker fra EF-appen.
- Hold nye endepunkter så nær EF-appen som dataene tillater, og skriv avvikene i README-en.

# Issues og ordliste

### Issue tracker

Issues og spesifikasjoner ligger som markdown-filer under `.scratch/<feature>/`. Se `docs/agents/issue-tracker.md`.

### Triage labels

Standardrollene (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`), skrevet som `Status:`-linje i issue-filen. Se `docs/agents/triage-labels.md`.

### Ordliste

Ordlisten heter `CONTEXT.md` (på rot), ikke `GLOSSARY.md`. Les og oppdater den der en skill nevner `GLOSSARY.md`. ADR-er ligger i `docs/adr/`.
