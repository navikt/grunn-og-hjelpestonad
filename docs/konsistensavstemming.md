# Konsistensavstemming og forskjeller fra BA

Konsistensavstemmingen i grunn-og-hjelpestønad følger samme meldingsflyt som BA: startmelding,
datameldinger og avsluttmelding. Implementasjonen har likevel en egen planleggingsfase og en annen
måte å koordinere batchene på.

Dokumentet beskriver forskjellene mellom de to løsningene. [ADR-0019](adr/ADR-0019-grensesnittavstemming-som-i-ba.md) gjelder
grensesnittavstemming og begrunner ikke i seg selv valgene i konsistensavstemmingen.

## Datoer og aktivering

De 12 avtalte datoene for 2027 ligger i `Konsistensavstemmingsdatoer.kt`. Datoene valideres som
en ikke-tom, stigende liste uten duplikater. Kjøringene starter klokken 22.00 i `Europe/Oslo`.
Datoene aktiveres ikke ved deploy.

Kall `POST /api/oppdrag/konsistensavstemming/aktiver` uten request-body for å aktivere
taskkjeden. Endepunktet krever delegert brukertoken med
prosesseringsrollen. Vellykket aktivering gir `204 No Content`.
Endepunktet skal senere begrenses til forvaltere. Inntil da gjelder prosesseringsrollen.

Aktiveringen oppretter bare første kommende plan-task med triggertid klokken 22 på datoen.
Etter fullført avstemming leser avslutnings-tasken datolisten på nytt og oppretter én ny plan-task
for den første datoen som er større enn den fullførte avstemmingsdatoen.
Nye og endrede fremtidige datoer fanges dermed opp uten ny aktivering. En task som allerede er
opprettet, beholder avstemmingstidspunktet i payloaden og sin triggertid, også hvis datoen fjernes
eller endres i listen.

Ferdigkjørte datoer kan fjernes fra datolisten. Behold datoer som fortsatt skal planlegges, og legg
inn og deploy nye datoer før siste kjøring fullføres. Ved overgang fra 2027 til 2028 kan listen
erstattes med 2028-datoene når siste 2027-kjøring er opprettet og ingen andre 2027-datoer gjenstår
å planlegge. Siste 2027-kjøring oppretter da første 2028-kjøring når den fullføres.

Siste planlagte dato leses fra plan-taskenes payload i `prosessering_task`. En transaksjonslås
serialiserer aktivering og videreføring av kjeden, også før første task finnes. Gjentatte og samtidige kall
oppretter ikke parallelle kjeder. Ingen egen jobbtabell er nødvendig. Taskhistorikken må beholdes
for at kontrollen av tidligere aktivering skal fungere. Taskene beholdes ved omstart. Det er ingen scheduler eller
ventende kontrolltask. Listen må utvides før siste kjøring fullføres, ellers stopper kjeden.
Ved første aktivering utelates passerte kjøretidspunkter. Hvis ingen kommende datoer finnes,
svarer endepunktet med `409 Conflict`. Aktivering av en kjede som allerede er startet, gjør ingenting.
Hvis kjeden har avsluttet fordi den gikk tom for datoer, starter den ikke igjen ved deploy av nye
datoer eller et nytt aktiveringskall. Taskhistorikken viser fortsatt at kjeden tidligere er aktivert.

### Påminnelse om nye datoer

I `KonsistensavstemmingsdatoerTest.kt` feiler testen
`avstemmingsdatoer må være definert mer enn 60 dager frem i tid` når siste dato er 60 dager unna
eller nærmere. Testen bruker dagens dato i `Europe/Oslo`. Med dagens liste begynner den å feile
24. september 2027, før siste kjøring 23. november 2027.

Påminnelsen kommer når testene kjøres, for eksempel i vanlige bygg. Det er ingen tidsstyrt workflow
for testen. En oppdatert liste som gir grønn test, må også deployes før siste kjøring fullføres.

### Manuell kjøring

Aktiveringsendepunktet starter den planlagte kjeden. API-et har ikke et eget endepunkt for en ekstra
avstemming som skal starte nå eller for en valgfri dato. En eksisterende task kan kjøres om manuelt
gjennom prosesseringen.

Plan-taskens payload inneholder avtalt avstemmingstidspunkt. Før uttrekk og lagring kontrollerer tasken
at dette tidspunktet er nådd. Manuell omkjøring endrer `trigger_tid` til nå, men endrer ikke payloaden
og kan derfor ikke starte avstemmingen for tidlig. Ved forsinket kjøring brukes fortsatt avtalt
avstemmingstidspunkt som dato for grunnlaget og videreføring av kjeden.

## Flyten i grunn-og-hjelpestønad

Koden ligger i [pakken `oppdrag/konsistensavstemming`](../apps/sak/src/main/kotlin/no/nav/grunn/og/hjelpestonad/oppdrag/konsistensavstemming).
Rekkefølgen på taskene står i [TaskFlyt.kt](../apps/sak/src/main/kotlin/no/nav/grunn/og/hjelpestonad/oppdrag/konsistensavstemming/KonsistensavstemmingTaskFlyt.kt).

```mermaid
flowchart TD
    X["Aktiveringsendepunkt"] --> B["Start databasetransaksjon"]
    B --> C["Finn kommende datoer i koden"]
    C --> D{"Finnes kommende datoer?"}
    D -- Nei --> E["Avvis med 409 Conflict"]
    D -- Ja --> F["Hvis taskhistorikken ikke viser en startet kjede:<br/>Opprett én plan-task med avtalt tidspunkt<br/>og triggertid kl. 22"]
    F --> H["Commit plan-tasken"]

    H --> I["Taskmotor plukker plan-tasken<br/>kl. 22 på kjøredatoen"]
    I --> TID{"Er avtalt tidspunkt nådd?"}
    TID -- Nei --> V["Stopp plan-tasken med feil"]
    TID -- Ja --> J["Lag avstemmingsplan<br/>Velg siste oppdrag per fagsak<br/>Behold oppdrag med relevante andeler<br/>Del i batcher på maks. 500"]
    J --> L{"Har planen batcher?"}
    L -- Nei --> V["Stopp plan-tasken med feil"]
    L -- Ja --> K["Start-task<br/>Send startmelding til Oppdrag"]
    K --> M["Én forberedelses-task per batch<br/>Bygg avstemmingsgrunnlaget"]
    M --> N{"Har batchen data?"}
    N -- Ja --> O["Sende-task<br/>Send batchen til Oppdrag"]
    N -- Nei --> W["Stopp forberedelses-tasken med feil"]
    O --> P["Marker batchen fullført"]
    P --> Q{"Er alle batcher fullført?"}
    Q -- Nei --> R["Vent på resterende batcher"]
    Q -- Ja --> S["Opprett avslutnings-task"]
    S --> T["Send avsluttmelding til Oppdrag"]
    T --> U["Marker avstemmingen FULLFØRT"]
    U --> Y{"Finnes en dato etter fullført dato<br/>i gjeldende datoliste?"}
    Y -- Ja --> Z["Opprett neste plan-task<br/>i samme transaksjon som fullføringen"]
    Z --> I
    Y -- Nei --> SLUTT["Kjeden er avsluttet"]
```

Feil før commit ruller tilbake taskopprettelsen. Aktiveringskallet kan
da forsøkes på nytt. Feil i selve avstemmingen gir en stoppet task.
Passerte kjøretidspunkter tas ikke med ved aktivering.

```text
LagKonsistensavstemmingsplanTask.opprett(transaksjonId, triggerTid)
  └─ LagKonsistensavstemmingsplanTask
       └─ StartKonsistensavstemmingTask
            ├─ ForberedKonsistensavstemmingBatchTask (batch 1)
            │    └─ SendKonsistensavstemmingBatchTask
            ├─ ForberedKonsistensavstemmingBatchTask (batch 2)
            │    └─ SendKonsistensavstemmingBatchTask
            └─ ...
                 └─ AvsluttKonsistensavstemmingTask når alle batcher er fullført
```

1. **Lag planen.** Servicen bruker avtalt avstemmingstidspunkt fra plan-taskens payload som skjæringstidspunkt,
   også når tasken kjøres forsinket. Servicen kontrollerer at siste oppdrag per fagsak til og med dette tidspunktet
   har avklart status, også ved opphør. Utvalget beholder bare siste oppdrag med minst én andel med beløp
   ulik null og sluttdato på eller etter avstemmingsdatoen, eller uten sluttdato. Fremtidige andeler tas med.
   Filtreringen skjer etter at siste oppdrag er valgt, slik at et opphør ikke gir treff på et eldre oppdrag.
   Servicen stopper hvis utvalget er tomt. Behandlings-ID-ene fordeles i
   batcher på maksimalt 500. Plan-tasken lagrer tidspunktet i `konsistensavstemming` og de valgte
   behandlings-ID-ene i `konsistensavstemming_batch`. Start-tasken får bare `transaksjonId`.
   Oppdrag opprettet etter avtalt tidspunkt påvirker ikke utvalget,
   selv om de er opprettet før den forsinkede tasken kjøres.
2. **Send startmeldingen.** Start-tasken henter tidspunktet og batchnumrene fra databasen. Den sender
   en tom forespørsel med `sendStartmelding = true`, markerer kjøringen som `STARTET` og oppretter en
   forberedelses-task per batch med `transaksjonId` og `batchnummer`.
3. **Forbered batchen.** Servicen henter oppdragene for behandlings-ID-ene som er lagret for batchen
    og bygger avstemmingsgrunnlaget. Den finner ikke siste behandling på nytt. Forberedelses-tasken
    lagrer grunnlaget på batchraden, markerer den som `KLARGJORT` og oppretter sende-tasken i samme
    transaksjon. Payloaden til sende-tasken inneholder `transaksjonId` og `batchnummer`.
4. **Send batchen.** Sende-tasken leser grunnlaget fra batchraden. Etter vellykket svar markerer den
    batchen som `FULLFØRT` og fjerner det lagrede grunnlaget. Batchen som fullfører sist, oppretter
    avslutnings-tasken.
5. **Avslutt.** Avslutnings-tasken bruker `transaksjonId` til å kontrollere at alle batcher er fullført
     og hente avstemmingstidspunktet. Den sender en tom forespørsel med `sendAvsluttmelding = true`,
     markerer kjøringen som `FULLFØRT` og oppretter neste kjøring fra gjeldende datoliste.
     Taskopprettelse og lokal fullføring
    skjer i samme transaksjon.

En plan uten batcher avvises før status lagres og start-tasken opprettes. En batch uten
avstemmingsoppdrag stopper forberedelses-tasken uten å fullføre batchen eller opprette avslutnings-tasken.
Utvalget filtreres før batching, så hver batch skal inneholde data.
Kjøringen skal ikke sende start- og avsluttmelding uten data imellom.

`KonsistensavstemmingStatusService` koordinerer statusovergangene gjennom
`KonsistensavstemmingStatusRepository`. Ved sending holder den en databaselås på kjøringen gjennom
HTTP-kallet. Dermed sendes bare én batch om gangen innen samme kjøring. Batchnumrene bestemmer
ikke nødvendigvis senderekkefølgen.

## Hva som skiller løsningen fra BA

Sammenligningen bruker BA-revisjon
[`5250355aad75720bcf9088bb3671fe53afe8c6c9`](https://github.com/navikt/familie-ba-sak/tree/5250355aad75720bcf9088bb3671fe53afe8c6c9).
I BA betyr `Batch` hele kjøringen, mens `DataChunk` tilsvarer det vi kaller en batch her.

| Område | BA | Grunn-og-hjelpestønad |
|---|---|---|
| Taskmotor | `familie.prosessering`, JSON-payload og `doTask()` | `efterlatte.prosessering`, typet payload og `utfor()` |
| Utvalg | Start-tasken finner siste iverksatte behandlinger på løpende fagsaker etter startmeldingen | En egen plan-task velger siste oppdrag per fagsak med relevante utbetalingsandeler før startmeldingen |
| Datagrunnlag | Relevante andeler fra beregningslaget gir behandlings- og periodereferanser | Lagrede `OppdragResultat` og `Utbetalingsandel` brukes til å bygge utbetalingsoppdrag |
| Kontrakt | Sender `PerioderForBehandling` til `/v2/konsistensavstemming` | Sender `KonsistensavstemmingRequest` med utbetalingsoppdrag til `/api/konsistensavstemming` |
| Fremdrift | `Batch` med kjørestatus og `DataChunk.erSendt` | Egne statuser for kjøring og batch: `OPPRETTET`, `STARTET`/`KLARGJORT` og `FULLFØRT` |
| Avslutning | Start-tasken oppretter avslutnings-tasken. Den utsetter seg i 15 minutter hvis datachunker gjenstår | Batchen som fullfører sist, oppretter avslutnings-tasken |
| Sending | Forberedelses-taskene planlegges med tre sekunders mellomrom | Lås på kjøringen gir én datasending om gangen |
| Prøvekjøring | `sendTilØkonomi` styrer om meldinger sendes | Ingen tilsvarende innstilling i denne flyten |

### Hvorfor vi bruker BA som referanse for batching

Grunn-og-hjelpestønad skal håndtere vesentlig flere saker enn kontantstøtte (KS) og enslig forsørger
(EF). Derfor bruker vi BAs oppdeling i batcher som referanse. Saksvolumet gjør det relevant å dele
arbeidet i flere tasker fremfor å bygge og sende hele avstemmingsgrunnlaget i én task.

Hver batch omfatter maksimalt 500 valgte behandlinger. Oppdelingen begrenser hvor mye grunnlag
hver forberedelses-task må bygge, og hvor stor hver datasending blir. Hvis én batch feiler,
kan den følges opp uten å bygge grunnlaget på nytt for alle de andre batchene.

### Ulik datamodell og kontrakt krever tilpasning

BA grupperer relevante andeler etter kildebehandling og sender periode-ID-ene til mottakeren.
Grunn-og-hjelpestønad bygger i stedet utbetalingsoppdrag fra sin lagrede oppdragshistorikk.
`LagKonsistensavstemming.kt` henter linjens opplysninger fra kildeoppdraget og bruker gjeldende
periode og beløp fra andelen i det valgte oppdraget. Dermed beholder linjen kildereferansen selv
om siste behandling ikke har sendt en ny linje.

Denne forskjellen forklarer behovet for egen mapping. Ulik taskmotor forklarer også forskjeller
i payloadtyper og måten neste task opprettes på.

### Planlegging og avslutning er egne designvalg

Den separate plan-tasken gjør at uavklarte oppdrag stopper kjøringen før startmeldingen sendes.
Utvalget lagres før batchene behandles, men krever en ekstra task og klassen
`Konsistensavstemmingsplan`. Dette følger ikke automatisk av BA-mønsteret.

Avslutning etter siste fullførte batch unngår BAs gjentatte sjekk med 15 minutters ventetid.
Til gjengjeld må statuslaget koordinere fullføring og opprettelse av avslutnings-tasken med låser.
Statusmodellen og avslutningsmekanismen er derfor egne valg, ikke nødvendige følger av ulik taskmotor.

## Feil og omkjøring

Start-, sende- og avslutnings-taskene har `maxAntallFeil = 1`. Ved et usikkert leveringsutfall må
utfallet undersøkes før manuell omkjøring. Grunnlaget beholdes på batchraden til batchen er fullført,
slik at en omkjøring bruker samme forespørsel.

Plan-tasken hopper over uttrekk og taskopprettelse hvis statusraden for avstemmingen allerede finnes.
Planen, statusradene og start-tasken lagres i samme transaksjon. Omkjøring av plan-tasken oppretter
derfor ikke en ny plan eller start-task og nullstiller ikke fremdriften.

Statuskontrollene hopper over steg som er registrert som fullført. De garanterer ikke mot dobbel
sending hvis prosessen krasjer etter at mottakeren har mottatt data, men før lokal fullføring er
lagret. Taskmotorens `Reaper` kan også gjenopprette tasker etter krasj uavhengig av `maxAntallFeil`.

### Startmeldingen kan sendes dobbelt ved krasj

Start-tasken låser avstemmingsraden, sender startmeldingen til `familie-oppdrag-backend` og markerer
deretter avstemmingen som `STARTET`. Låsen hindrer samtidige sendinger for samme avstemming.
Hvis mottakeren har sendt startmeldingen videre og vår prosess krasjer før databasetransaksjonen
committes, står lokal status fortsatt som `OPPRETTET`. Et nytt forsøk kan da sende startmeldingen
igjen med samme `transaksjonId`. Timeout kan også gi et usikkert leveringsutfall.

En egen start-task sikrer at planen allerede er lagret før sendingen begynner, men gir ingen garanti
mot dobbel sending. `maxAntallFeil = 1` hindrer heller ikke nye forsøk gjennom manuell omkjøring
eller `Reaper` etter krasj. Ved usikkert leveringsutfall må startmeldingens status undersøkes hos
mottakeren før manuell omkjøring.

Vi beholder denne begrensningen. Vi innfører ikke ny deduplisering eller leveringsmekanisme i denne
endringen. En garanti mot dobbel startmelding krever at mottakeren håndterer gjentatte forespørsler
med samme `transaksjonId`, også ved krasj mellom MQ-sending og lagring av leveringsstatus.

## Følg flyten med debuggeren

I [KonsistensavstemmingTest](../apps/sak/src/test/kotlin/no/nav/grunn/og/hjelpestonad/oppdrag/konsistensavstemming/KonsistensavstemmingTest.kt)
viser testen `sender hver batch i egen task med samme tidspunkt og ID og avslutter etter siste batch`
stegene eksplisitt. Sett breakpoint på `startTask.utfor(...)` og følg testen nedover.
Testen bruker payloadene som taskene oppretter, og kontrollerer resultatet etter hvert steg.

Testen starter med en ferdig plan og mocker bygging av grunnlaget, statuslaget og HTTP-klienten.
Den viser task-flyten, men verifiserer ikke databasearbeid eller taskmotoren.
Testen `klargjør hele ID-utvalget i batcher med høyst 500 oppdrag før start` viser planleggingssteget.
[KonsistensavstemmingStatusTest](../apps/sak/src/test/kotlin/no/nav/grunn/og/hjelpestonad/oppdrag/konsistensavstemming/KonsistensavstemmingStatusTest.kt)
dekker blant annet lagret fremdrift, rollback og samtidig fullføring.

## Kilder i BA

- [Start-tasken](https://github.com/navikt/familie-ba-sak/blob/5250355aad75720bcf9088bb3671fe53afe8c6c9/src/main/kotlin/no/nav/familie/ba/sak/task/KonsistensavstemMotOppdragStartTask.kt)
- [Tasken som finner perioder](https://github.com/navikt/familie-ba-sak/blob/5250355aad75720bcf9088bb3671fe53afe8c6c9/src/main/kotlin/no/nav/familie/ba/sak/task/KonsistensavstemMotOppdragFinnPerioderForRelevanteBehandlingerTask.kt)
- [AvstemmingService](https://github.com/navikt/familie-ba-sak/blob/5250355aad75720bcf9088bb3671fe53afe8c6c9/src/main/kotlin/no/nav/familie/ba/sak/integrasjoner/%C3%B8konomi/AvstemmingService.kt)
- [Avslutnings-tasken](https://github.com/navikt/familie-ba-sak/blob/5250355aad75720bcf9088bb3671fe53afe8c6c9/src/main/kotlin/no/nav/familie/ba/sak/task/KonsistensavstemMotOppdragAvsluttTask.kt)
- [OppdragBackendKlient](https://github.com/navikt/familie-ba-sak/blob/5250355aad75720bcf9088bb3671fe53afe8c6c9/src/main/kotlin/no/nav/familie/ba/sak/integrasjoner/%C3%B8konomi/OppdragBackendKlient.kt)
