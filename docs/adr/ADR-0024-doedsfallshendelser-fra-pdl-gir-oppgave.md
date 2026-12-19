# ADR-0024: Dødsfallshendelser fra PDL gir oppgave om å vurdere konsekvens for ytelse

**Dato:** 2026-12-15
**Status:** Foreslått
**Beslutningstakere:** Teamet som forvalter grunn- og hjelpestønad

## Kontekst

Når en bruker dør, må saksbehandler vurdere hva det betyr for ytelsen. I dag får
saksbehandler ikke vite om det.

PDL publiserer alle endringer i personopplysninger på `pdl.leesah-v1`. Meldingene
er Avro og har skjemaet sitt i schema registry. Topicen har hendelser om alle
personer og alle opplysningstyper. Dødsfall har opplysningstypen `DOEDSFALL_V1`.
Kafka sletter meldingene etter 30 dager, både i dev og prod. Nøkkelen er gjeldende
aktør-ID.
Hver hendelse har `hendelseId`, `personidenter` (både fnr og aktør-ID),
`opplysningstype` og `endringstype`, som er `OPPRETTET`, `KORRIGERT`,
`ANNULLERT` eller `OPPHOERT`.

ADR-0023 har allerede en flyt der en hendelse gir en `VUR_KONS_YTE`-oppgave. Denne
ADR-en beskriver bare hvordan dødsfall avviker fra den.

## Beslutning

Vi lytter på `pdl.leesah-v1` i `apps/sak` og lager samme type oppgave som for
INST2, med teksten «Bruker har fått endret opplysning om dødsfall i PDL».
Alle endringstyper gir samme oppgave. Teksten er formulert slik at den også
stemmer når en registrering av dødsfall annulleres.

Utvalget av fagsaker og behandlinger er det samme som i ADR-0023: åpen
behandling går foran løpende ytelse. Reglene ligger i `HendelseRegler`, og
`VurderKonsekvensForYtelseOppgaveService` bruker dem for begge hendelsestypene.
For dødsfall avgjøres løpende ytelse av dødsdatoen i stedet, med
`DødsfallRegler` og en egen inngang i servicen. INST2 er uendret. Se under.

### Vent én time og slå opp gjeldende dødsfall i PDL

PDL sender ofte korrigeringer og annulleringer rett etter en hendelse.
`PersonhendelseService` lager derfor tasken med `triggerTid` én time fram. Det
gjelder alle personhendelsetyper. BA venter også én time.

Når tasken kjører, henter den gjeldende dødsfall fra PDL med den aktive identen
til fagsakpersonen og maskintoken:

- **Personen er ikke registrert som død** (for eksempel annullert): ingen oppgave.
- **Personen er død:** oppgave hvis fagsaken har åpen behandling, eller hvis
  siste iverksatte behandling har utbetaling fra og med første dag i måneden
  etter dødsmåneden (`DødsfallRegler`). Dødsdatoen kan ligge langt tilbake i
  tid, så publiseringsmåneden sier ikke noe om hvilke utbetalinger som er feil.
- **Dødsdato mangler i PDL:** tasken legger samme hendelse i kø på nytt én dag
  fram, uten grense for antall forsøk, slik BA gjør.

Regelen forutsetter at ytelsen ikke skal utbetales etter måneden personen døde.
Det må bekreftes av fag.

### Personhendelser som felles inngang

Lytteren, tabellen og tasken gjelder personhendelser generelt, ikke bare dødsfall.
Enumen `Personhendelsetype` sier hvilke opplysningstyper vi reagerer på. Foreløpig
har den bare `DØDSFALL` (`DOEDSFALL_V1`). `HåndterPersonhendelseTask` har typen i
payloaden og en uttømmende `when`, så en ny type må få egen håndtering før koden
kompilerer. Flytting kan legges til her senere. Identendringer kommer på
`pdl.aktor-v2` og hører ikke hjemme i denne lytteren.

### Avvik fra ADR-0023

- **Avro uten kodegenerering.** `PersonhendelseKafkaListener` leser meldingen
  som `GenericRecord` og leser bare `hendelseId`, `opplysningstype` og
  `personidenter`. Vi kopierer ikke skjemaet, og nye felt i skjemaet påvirker
  oss ikke. Nøkkelen leses ikke (`ByteArrayDeserializer`).
- **Filter før databasen.** Alt som ikke er en `Personhendelsetype`, hoppes over før
  vi slår opp noe, fordi volumet på topicen er stort.
- **Alle personidenter.** Personen slås opp i `personident` med alle identene
  i hendelsen.
- **Egen task og egen tabell.** `HåndterPersonhendelseTask` og
  `pdl_personhendelse` (`hendelse_id TEXT`), så personhendelser og INST2 kan skilles i
  prosesseringsoversikten.
- **Endringstype og dødsdato leses ikke fra hendelsen.** Tasken henter
  gjeldende dødsfall fra PDL i stedet, så den ser korrigeringer og
  annulleringer som har kommet etterpå.

Startpunkt, feilhåndtering, offset-commit, duplikatkontroll, enhet og logging
følger ADR-0023. Første gang consumer-gruppen leser, starter den på `earliest`.
Det er høyst 30 dager med meldinger, og tabellen `pdl_personhendelse` hindrer at
en melding som leses på nytt, gir en ny oppgave. Feilmeldingen sier at feilen må rettes innen 30 dager. Verken recorden eller `GenericRecord` logges, fordi `toString()` på
dem tar med personidentene.

### Av og på

`pdl-personhendelser.enabled` styrer om lytteren starter. Den er på i dev
og av ellers. Rollback følger ADR-0023.

## Alternativer vurdert

### Generert Avro-klasse fra skjemaet til PDL

- **Fordeler:** Typede felt.
- **Ulemper:** Vi må kopiere og vedlikeholde skjemaet for å lese tre felt.

### `latest`

- **Fordeler:** Dødsfall fra før lytteren startet, gir ingen oppgave.
- **Ulemper:** `auto.offset.reset` slår også inn når consumer-gruppen mister
  offset, for eksempel etter å ha vært inaktiv lenger enn Kafka beholder offset,
  eller når offset peker på meldinger Kafka har slettet. Da hopper consumeren
  stille til slutten av topicen, og vi mister hendelsene i mellom.

### Egen tekst per endringstype

- **Fordeler:** Saksbehandler ser om dødsfallet er registrert eller annullert.
- **Ulemper:** Flere forgreninger og flere felt å parse, for en forskjell
  saksbehandler uansett må sjekke i PDL.

## Nav-spesifikke vurderinger

### Sikkerhet og personvern

- Vi lagrer ingenting om personer uten sak hos oss.
- Verken tasken eller `pdl_personhendelse` lagrer fnr eller dødsdato. Tasken
  henter dødsdatoen fra PDL når den kjører.
- Fnr logges bare til `secureLogger`. `Personhendelse.toString()` tar
  ikke med personidentene.
- Innsyn i task-payload for prosesseringsrollen er det samme åpne punktet som
  i ADR-0023.

### Observerbarhet

Som ADR-0023: Kafka-lag i Nais Console og stoppede `HåndterPersonhendelseTask`
i prosesseringsoversikten. Ingen egne metrikker eller varsler.

## Konsekvenser

### Positive

- Saksbehandler får vite om dødsfall for brukere med åpen sak eller løpende
  ytelse.
- INST2 og dødsfall deler regler og oppretting av oppgaven.
- Et dødsfall som annulleres innen en time, gir ingen oppgave.

### Negative

- En korrigering som kommer mer enn en time etter hendelsen, gir en ny oppgave
  med samme tekst. Kommer flere hendelser for samme dødsfall innen en time,
  og personen fortsatt er død, gir hver av dem en oppgave. Å oppdatere en åpen
  oppgave i stedet er en egen oppgave.
- En annullering gir ingen oppgave, heller ikke når en tidligere hendelse har
  gitt en oppgave. Saksbehandler må da selv se at dødsfallet er annullert.
- Første oppstart gir oppgaver for dødsfall de siste 30 dagene for personer
  med sak hos oss.
- Uten lytteren på `pdl.aktor-v2` mister vi hendelser for personer som har
  fått ny ident, som i ADR-0023.

### Risiko

- Får et dødsfall aldri dødsdato i PDL, lages en ny task hver dag uten at noen
  varsles.
- Tasken feiler hvis PDL ikke svarer, og prøver på nytt etter
  `lagEksponentiellBackoffPolicy`.
- Consumeren står stille ved feil, og vi har ikke varsel. Rettes ikke feilen
  innen 30 dager, mister vi hendelsen.

## Aksjonspunkter

- [ ] Godkjenn eller forkast ADR-en i teamet.
- [ ] Bekreft med fag at ytelsen ikke skal utbetales etter dødsmåneden.
- [ ] Bestill lesetilgang til `pdl.leesah-v1` i `nav-dev`: legg appen til i `acl` i
  [`.nais/dev-gcp/topics/leesah-v1.yaml`](https://github.com/navikt/pdl/blob/main/.nais/dev-gcp/topics/leesah-v1.yaml)
  i navikt/pdl.
- [ ] Før `pdl-personhendelser.enabled=true` i prod:
  - [ ] Bestill lesetilgang i `nav-prod` i
    [`.nais/prod-gcp/topics/leesah-v1.yaml`](https://github.com/navikt/pdl/blob/main/.nais/prod-gcp/topics/leesah-v1.yaml).
  - [ ] Punktene i ADR-0023 som gjelder begge flytene (`pdl.aktor-v2`, innsyn i payload, lagringstid).
