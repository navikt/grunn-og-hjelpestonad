# ADR-0021: Iverksetting som en kjede av tasker

**Dato:** 2026-12-03
**Status:** Foreslått

## Beslutning

Når beslutter godkjenner et vedtak, iverksetter vi det med en kjede av tasker.
Hver task oppretter neste task når den selv er ferdig. Behandlingen får status
`FERDIGSTILT` først i siste task, etter at PDF, oppdrag, journalføring og
distribusjon er fullført.

`BeslutterService.godkjennVedtak` starter kjeden. Den setter status
`IVERKSETTER_VEDTAK`, lagrer beslutteren på brevet og oppretter `LagPdfTask`.
Den oppretter også to tasker utenfor kjeden: `FerdigstillOppgaveTask` og
`SendVedtakTilInfotrygdFeedTask` (bare ved innvilgelse). De to kjører ved siden
av kjeden, og rekkefølgen mellom dem og kjeden spiller ingen rolle.

```mermaid
flowchart TD
    godkjenn["BeslutterService.godkjennVedtak<br/>status IVERKSETTER_VEDTAK"]

    godkjenn --> lagPdf["LagPdfTask<br/>toggle sak-lagpdf"]
    godkjenn -.-> ferdigstillOppgave["FerdigstillOppgaveTask<br/>(utenfor kjeden)"]
    godkjenn -.->|bare ved innvilgelse| infotrygd["SendVedtakTilInfotrygdFeedTask<br/>(utenfor kjeden)"]

    lagPdf --> iverksettOppdrag["IverksettOppdragTask"]

    iverksettOppdrag -->|Sendt eller AlleredeIverksatt| hentStatus["HentOppdragStatusTask<br/>venter 30 s før første forsøk"]
    iverksettOppdrag -->|vedtaket endrer ikke utbetaling,<br/>IngentingÅSende eller IngenEndring| journalfør

    hentStatus -->|KVITTERT_OK| journalfør["JournalførVedtaksbrevTask<br/>toggle sak-journalfoer"]
    hentStatus -->|annen status: kaster og prøver<br/>på nytt i opptil 24 timer| hentStatus

    journalfør --> distribuer["DistribuerVedtaksbrevTask<br/>toggle sak-distribuer"]
    distribuer --> ferdigstillBehandling["FerdigstillBehandlingTask<br/>status FERDIGSTILT"]
```

## Kontekst

Iverksettingen kaller flere eksterne systemer: familie-dokument for PDF, OS via
familie-oppdrag-backend, dokarkiv og dokdist. Hvert kall kan feile og må kunne
prøves på nytt uten at stegene før kjøres en gang til.

Rekkefølgen er fast:

- OS skal ikke få oppdraget før brevet finnes som PDF.
- Vi journalfører først når OS har kvittert `KVITTERT_OK`.
- Distribusjonen trenger journalpost-ID-ene fra journalføringen.
- `FERDIGSTILT` betyr at iverksettingen er fullført. `BehandlingRepository`
  bruker statusen til å finne siste iverksatte behandling og åpne behandlinger.

Flere av valgene tas underveis. Vedtaket avgjør om vi sender noe til OS, og
svaret fra OS avgjør om vi går videre eller venter.

## Hvorfor hver task oppretter neste

Prosesseringsbiblioteket (`efterlatte-prosessering`) har ingen avhengigheter
mellom tasker. En task som opprettes, kan plukkes med en gang. Hvis
`godkjennVedtak` opprettet alle taskene, ville de kjørt samtidig.

En task oppretter neste task med `taskService.opprett` eller
`kontekst.opprettNesteTask`. Begge skriver i samme transaksjon som steget.
Enten blir steget fullført og neste task opprettet, eller ingen av delene.
Vi bruker ikke `opprettIEgenTransaksjon` i kjeden.

## Konsekvenser

- Flyten er spredt over flere klasser. Dette dokumentet og KDoc på
  `godkjennVedtak` viser hele kjeden. Oppdater begge når du endrer et steg.
- En task som feiler, stopper kjeden der den er. Behandlingen blir stående i
  `IVERKSETTER_VEDTAK` til tasken lykkes eller noen følger den opp.
- `FerdigstillOppgaveTask` og `SendVedtakTilInfotrygdFeedTask` kan feile uten at
  det stopper kjeden. Behandlingen kan derfor være `FERDIGSTILT` selv om
  Infotrygd ikke har fått beskjed ennå.

## Alternativer vi har vurdert

- **Opprette alle taskene i `godkjennVedtak`:** gir ikke riktig rekkefølge,
  fordi biblioteket ikke støtter avhengigheter mellom tasker.
- **En egen klasse som bestemmer neste task:** samler flyten i én fil, men gir
  et ekstra lag å følge. Vi vurderer det på nytt hvis flere flyter får lignende
  kjeder.
- **Én stor task:** et nytt forsøk ville kjørt alle stegene på nytt, også kall
  mot OS og dokarkiv som allerede har lyktes.
