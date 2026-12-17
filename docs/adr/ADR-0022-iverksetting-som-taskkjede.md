# ADR-0022: Iverksetting som en kjede av tasker

**Dato:** 2026-12-04
**Status:** Foreslått

## Beslutning

Når beslutter godkjenner et vedtak, iverksetter vi det med en kjede av tasker.
Rekkefølgen står ett sted: `hentNesteIverksettingstask` i
`iverksett/iverksettingsflyt/Iverksettingsflyt.kt`. Taskene vet ikke hvilken
task som kommer etter dem. Når en task er ferdig, kaller den
`kontekst.opprettNesteIverksettingstask()`, og flyten velger neste task ut fra
`kontekst.task.type`. Bare `IverksettOppdragTask` sender med
`erOppdragIverksatt`, fordi det avgjør neste task.

Behandlingen får status `FERDIGSTILT` først i siste task, etter at PDF,
oppdrag, journalføring og distribusjon er fullført.

Flyten, felles taskdata og taskene fra `LagPdfTask` til
`DistribuerVedtaksbrevTask` ligger i pakken `iverksett.iverksettingsflyt`.
Testene ligger i samme pakke under `src/test/kotlin`.
`FerdigstillBehandlingTask` og testen til den ligger fortsatt i `behandling`.

`BeslutterService.godkjennVedtak` starter kjeden. Den setter status
`IVERKSETTER_VEDTAK`, lagrer beslutteren på brevet og oppretter første task med
`hentFørsteIverksettingstask()`. Den oppretter også to tasker utenfor kjeden:
`FerdigstillOppgaveTask` og `SendVedtakTilInfotrygdFeedTask` (bare ved
innvilgelse). De to kjører ved siden av kjeden, og rekkefølgen mellom dem og
kjeden spiller ingen rolle.

```mermaid
flowchart TD
    godkjenn["BeslutterService.godkjennVedtak<br/>status IVERKSETTER_VEDTAK"]

    godkjenn --> lagPdf["LagPdfTask<br/>toggle sak-lagpdf"]
    godkjenn -.-> ferdigstillOppgave["FerdigstillOppgaveTask<br/>(utenfor kjeden)"]
    godkjenn -.->|bare ved innvilgelse| infotrygd["SendVedtakTilInfotrygdFeedTask<br/>(utenfor kjeden)"]

    lagPdf --> iverksettOppdrag["IverksettOppdragTask"]

    iverksettOppdrag -->|"erOppdragIverksatt = true<br/>(Sendt eller AlleredeIverksatt)"| hentStatus["HentOppdragStatusTask<br/>venter 30 s før første forsøk"]
    iverksettOppdrag -->|"erOppdragIverksatt = false<br/>(endrer ikke utbetaling eller IngenEndring)"| journalfør

    hentStatus -->|"KVITTERT_OK"| journalfør["JournalførVedtaksbrevTask<br/>toggle sak-journalfoer"]
    hentStatus -->|annen status: kaster og prøver<br/>på nytt i opptil 24 timer| hentStatus

    journalfør --> distribuer["DistribuerVedtaksbrevTask<br/>toggle sak-distribuer"]
    distribuer --> ferdigstillBehandling["FerdigstillBehandlingTask<br/>status FERDIGSTILT"]
```

Teksten på pilene viser resultatet eller statusen som avgjør om flyten går videre.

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

## Slik virker flyten

- `hentNesteIverksettingstask` er en ren funksjon med én `when` over den
  fullførte tasktypen. Den sammenligner med taskenes `TYPE.navn` og returnerer
  `NesteIverksettingstask` med tasktype og ventetid. Etter `IverksettOppdragTask`
  avgjør `erOppdragIverksatt` om vi henter status eller går rett til
  journalføring.
- Ukjente tasktyper og manglende resultat etter `IverksettOppdragTask` avvises
  som systemfeil før neste task opprettes.
- Alle taskene i kjeden har samme payload, `IverksettingTaskData(behandlingId)`.
  Det er nødvendig fordi `TaskType<P>` er typet på payload, og flyten må kunne
  sende samme payload videre til hvilken som helst task. Data en task trenger
  ut over `behandlingId`, henter den selv. `IverksettOppdragTask` henter for
  eksempel saksbehandleren fra `TotrinnskontrollService`.
- `FerdigstillBehandlingTask` er siste task og kaller ikke flyten.

`opprettNesteIverksettingstask` bruker `kontekst.opprettNesteTask`, som skriver
i samme transaksjon som steget. Enten blir steget fullført og neste task
opprettet, eller ingen av delene. Vi bruker ikke `opprettIEgenTransaksjon` i
kjeden.

## Konsekvenser

- Rekkefølgen leses i `hentNesteIverksettingstask` og testes i
  `IverksettingsflytTest`. En ny task i kjeden krever en ny gren i `when`.
  Tasktypene er strenger, så kompilatoren sjekker ikke at alle er dekket.
- Tasktestene bruker taskens egen type i konteksten og sjekker at neste task
  opprettes etter vellykket utføring, men ikke etter feil.
- Alle taskene i kjeden må bruke `IverksettingTaskData`. En task som trenger mer
  data, må hente den selv.
- En task som feiler, stopper kjeden der den er. Behandlingen blir stående i
  `IVERKSETTER_VEDTAK` til tasken lykkes eller noen følger den opp.
- `FerdigstillOppgaveTask` og `SendVedtakTilInfotrygdFeedTask` kan feile uten at
  det stopper kjeden. Behandlingen kan derfor være `FERDIGSTILT` selv om
  Infotrygd ikke har fått beskjed ennå.

## Alternativer vi har vurdert

- **Opprette alle taskene i `godkjennVedtak`:** gir ikke riktig rekkefølge,
  fordi biblioteket ikke støtter avhengigheter mellom tasker.
- **Hver task oppretter neste task selv:** var første versjon. Flyten ble spredt
  over seks klasser, og en leser måtte åpne alle for å se rekkefølgen.
- **En liste med tasktyper i rekkefølge:** kan ikke uttrykke grenen etter
  `IverksettOppdragTask` eller ventetiden før `HentOppdragStatusTask`.
- **Én stor task:** et nytt forsøk ville kjørt alle stegene på nytt, også kall
  mot OS og dokarkiv som allerede har lyktes.
