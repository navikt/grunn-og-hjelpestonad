# ADR-0023: Hendelser om institusjonsopphold gir oppgave om å vurdere konsekvens for ytelse

**Dato:** 2026-12-03
**Status:** Foreslått
**Beslutningstakere:** Teamet som forvalter grunn- og hjelpestønad

## Kontekst

Etter folketrygdloven § 6-8 får ikke bruker grunnstønad eller hjelpestønad i
perioder på institusjon, med noen unntak. ADR-0021 henter institusjonsopphold
fra INST2 når en behandling opprettes. Starter et opphold etter det, får
saksbehandler ikke vite om det.

Team-rocket publiserer en hendelse hver gang et opphold blir registrert,
endret, avsluttet eller annullert i INST2. Topicen er
`team-rocket.institusjon-opphold-hendelser` (`-q2` i dev). Den har én
partisjon. Kafka sletter meldingene etter 30 dager i prod og etter 12 timer i
dev. Topicen har hendelser om alle personer i INST2, ikke bare våre brukere.

Meldingen har `hendelseId`, `oppholdId`, `norskident`, `type`, `kilde`,
`naeringskode` og `institusjonstype`. Den har ingen datoer.
Institusjonstypen er en helseopplysning eller en opplysning om straffbare
forhold, jf. personvernforordningen artikkel 9 og 10.

Vi har tilgang i dev via
[navikt/institusjon#1831](https://github.com/navikt/institusjon/issues/1831).

## Beslutning

Vi lytter på topicen og lager en Gosys-oppgave av typen `VUR_KONS_YTE` med
teksten «Bruker har fått registrert institusjonsopphold». Det gjelder alle
hendelsestyper. Hver hendelse gir maksimalt én oppgave per fagsak.

### Hvem som får oppgave

Personen må ha en fagsak hos oss, og fagsaken må ha én av disse:

1. En åpen behandling, altså status ulik `FERDIGSTILT`. Den sist opprettede
   velges.
2. Løpende ytelse: siste iverksatte behandling har en utbetalingsandel som
   gjelder 12 måneder før måneden meldingen ble publisert, eller senere.

Vi går 12 måneder tilbake fordi hendelsen ikke har startdato, og et opphold kan
bli registrert lenge etter at det startet. Vi regner fra publiseringstidspunktet
(`ConsumerRecord.timestamp()`), ikke fra i dag. `HåndterInst2HendelseTask`
bruker behandlingene og andelene som finnes når den kjører, men ventetid i køen
flytter ikke datogrensen.

De to vilkårene er rene funksjoner etter ADR-0008, `HendelseRegler.finnSistOpprettedeÅpneBehandling`
og `HendelseRegler.harLøpendeYtelse`. `VurderKonsekvensForYtelseOppgaveService` sjekker dem i den
rekkefølgen og slår ikke opp andelene når fagsaken har en åpen behandling.
`HåndterInst2HendelseTask` kaller servicen. Dødsfallshendelser fra PDL bruker de samme reglene
og den samme servicen, se ADR-0024.

Vi finner personen bare i den lokale `personident`-tabellen og slår ikke opp i
PDL. Det forutsetter at tabellen har alle identene personen har hatt. Det
krever en lytter på `pdl.aktor-v2`, som er en egen ticket
(`.scratch/inst2-hendelser/issues/01-lytt-paa-pdl-aktor-v2.md`).

### Flyten

1. `Inst2KafkaHendelseListener` leser meldingen som tekst og parser bare
   `hendelseId` og `norskident`.
2. `Inst2KafkaHendelseService` finner fagsakene. For hver fagsak setter den inn en rad
   i `inst2_hendelse` med `ON CONFLICT DO NOTHING`. Bare en ny rad gir en
   `HåndterInst2HendelseTask` med `hendelseId`, `fagsakId` og den
   opprinnelige `publiseringsmåned`. Innsetting og kølegging deler transaksjon.
3. Offset committes etter hver melding (`ack-mode: record`), etter at
   transaksjonen er committet.
4. `HåndterInst2HendelseTask` henter behandlinger og andeler via
   `VurderKonsekvensForYtelseOppgaveService`. Hvis ingen
   behandling kvalifiserer, fullføres tasken uten å opprette en oppgave.
5. Ved treff oppretter samme task oppgaven i Gosys med en UUID fra `task.type`
   og `task.id`, så et nytt forsøk ikke gir en ny oppgave. Svarer Oppgave at
   oppgaven finnes fra før (409), henter vi den. Oppgaven lagres i `oppgave` med
   behandlingen.

Første gang consumer-gruppen leser, starter den på `earliest`. En melding som
leses på nytt, etter en krasj før offset ble committet eller etter at offset er
nullstilt, gir ikke ny task, fordi raden i `inst2_hendelse` finnes. Vi bruker
ikke `UNIQUE (type, payload)` i task-tabellen til dette. Den kaster ved
duplikat og ruller tilbake hele transaksjonen.

### Enhet

Vi sender `tildeltEnhetsnr = null`. Da fordeler Oppgave etter arbeidsfordelingen
i Norg2 via arbeidsfordeling-facade, som tar hensyn til geografi, skjerming og
adressebeskyttelse. Dagens flyter kopierer enheten fra en annen oppgave. Det
ville sendt oppgaven til feil kø hvis personen har fått adressebeskyttelse
etter at den oppgaven ble laget.

### Feil

En melding som feiler før den er lagt i kø, prøves på nytt hvert minutt uten grense
(`DefaultErrorHandler` med `FixedBackOff`). Consumeren står stille til feilen
er rettet, og vi hopper aldri over en melding. Feilmeldingen sier at feilen må
rettes innen 30 dager, ellers sletter Kafka meldingen. En melding uten innhold
(tombstone) regnes også som en feil.

Feil i `HåndterInst2HendelseTask` stopper ikke lytteren. Tasken bruker vanlig
retry med eksponentiell ventetid. Drift følger opp stoppede tasker i
prosesseringsoversikten.

### Av og på

`inst2-hendelser.enabled` styrer om lytteren starter. Den er på i dev og av
ellers.

Slå først av inntaket ved rollback. Behold versjonen som kjenner
`HåndterInst2HendelseTask` mens køen tømmes, og avklar hva som skal skje med
eventuelle stoppede tasker. En eldre versjon kan ikke kjøre dem. Ikke slett
radene i `inst2_hendelse` ved rollback.

## Alternativer vurdert

### PDL-oppslag per hendelse

- **Fordeler:** Finner personen også etter et identbytte, uten en egen lytter.
- **Ulemper:** Vi slår opp personer som ikke har sak hos oss. Consumeren står
  stille når PDL er nede.

### Kopiere enheten fra BEH_SAK-oppgaven

- **Fordeler:** Samme mønster som dagens oppgaver.
- **Ulemper:** Feil kø hvis personen har fått adressebeskyttelse eller
  skjerming etter at BEH_SAK-oppgaven ble laget.

### Hoppe over meldinger som ikke kan leses

- **Fordeler:** Én dårlig melding stopper ikke de neste.
- **Ulemper:** Vi mister hendelser uten at noen ser det. Teamet valgte å
  stoppe og rette feilen.

## Nav-spesifikke vurderinger

### Sikkerhet og personvern

- Vi lagrer ingenting om personer uten sak hos oss.
- Tasken lagrer `hendelseId`, `fagsakId` og publiseringsmåned. Verken
  tasken eller `inst2_hendelse` lagrer fødselsnummer.
- Prosesserings-API-et returnerer task-payload til brukere med
  prosesseringsrollen. Avklar om rollen skal se koblingen mellom fagsak og
  INST2-hendelse før flyten tas i bruk i prod.
- Vi parser ikke type og institusjonstype, og oppgaveteksten nevner ikke hva
  slags institusjon det gjelder.
- Vanlig logg får task-ID når tasken legges i kø, og behandlings-ID når
  oppgaven opprettes. `hendelseId` logges ikke der, og heller ikke hvilke
  fagsaker som ikke gir oppgave. Sammen med INST2 ville det vist hvem som har
  sak hos oss. Duplikater og fagsaker uten oppgave logges bare til
  `secureLogger`, som går til Team Logs.
- Feil fra parsing og behandling går med årsak bare til `secureLogger`.
  Unntaket Spring logger til vanlig logg, har ingen årsak og ikke fnr.
  `Inst2KafkaHendelse.toString()` tar ikke med fnr. Spring logger bare topic,
  partisjon og offset for recorden.
- Ingen auditlogg i lytteren, fordi den ikke viser noe til en ansatt.

### Observerbarhet

Følg Kafka-lag i Nais Console. Kontroller køalder og stoppede
`HåndterInst2HendelseTask` i
prosesseringsoversikten. Det er ikke lagt til egne metrikker eller varsler.

## Konsekvenser

### Positive

- Saksbehandler får vite om nye institusjonsopphold for brukere med åpen sak
  eller løpende ytelse.
- En melding som leses på nytt, gir ikke en ny oppgave.

### Negative

- Et opphold som endres flere ganger, gir flere oppgaver med samme tekst.
- Saksbehandler må slå opp i INST2 for å se hva som har skjedd.
- Uten lytteren på `pdl.aktor-v2` mister vi hendelser for personer som har
  fått ny ident.
- Valg og oppretting skjer i samme task, så et nytt forsøk velger behandling
  på nytt. Er behandlingen ferdigstilt i mellomtiden, kan oppgaven bli lagret
  på en annen behandling enn i første forsøk. Gosys-oppgaven er den samme,
  fordi UUID-en er den samme.

### Risiko

- Consumeren kan stå fast uten at noen ser det, fordi vi ikke har varsel. I
  dev forsvinner meldingene etter 12 timer.
- Norg2 må ha arbeidsfordeling for tema GRU, ellers feiler opprettelsen av
  oppgaven.

## Aksjonspunkter

- [ ] Godkjenn eller forkast ADR-en i teamet.
- [ ] Verifiser i dev at Oppgave fordeler `VUR_KONS_YTE` på tema GRU uten enhet.
- [ ] Verifiser i dev at lytteren fortsetter når en `HåndterInst2HendelseTask`
  feiler, og at drift
  kan finne og kjøre tasken på nytt uten å trenge rå payload.
- [ ] Før `inst2-hendelser.enabled=true` i prod:
  - [ ] Lytt på `pdl.aktor-v2` (`.scratch/inst2-hendelser/issues/01-lytt-paa-pdl-aktor-v2.md`).
  - [ ] Auditlogg visningen av INST2-data (`.scratch/inst2-hendelser/issues/03-auditlogg-visning-av-inst2-data.md`).
  - [ ] Avklar innsyn i payload for prosesseringsrollen.
  - [ ] Bestem lagringstid for task-payload og `inst2_hendelse` (`.scratch/inst2-hendelser/issues/04-lagringstid-for-inst2-hendelse.md`).
  - [ ] Bekreft at Behandlingskatalogen dekker hendelsene (`.scratch/inst2-hendelser/issues/05-bekreft-behandlingskatalogen.md`).
  - [ ] Bestill prod-tilgang til topicen hos team-rocket.
