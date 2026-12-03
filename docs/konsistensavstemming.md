# Konsistensavstemming og forskjeller fra BA

Konsistensavstemmingen i grunn-og-hjelpestønad følger samme meldingsflyt som BA: startmelding,
datameldinger og avsluttmelding. Implementasjonen har likevel en egen planleggingsfase og en annen
måte å koordinere batchene på.

Dette dokumentet beskriver koden per 3. desember 2026. Det dokumenterer forskjeller og konsekvenser,
ikke en ny arkitekturbeslutning. [ADR-0019](adr/ADR-0019-grensesnittavstemming-som-i-ba.md) gjelder
grensesnittavstemming og begrunner ikke i seg selv valgene i konsistensavstemmingen.

## Flyten i grunn-og-hjelpestønad

Koden ligger i [pakken `oppdrag/konsistensavstemming`](../apps/sak/src/main/kotlin/no/nav/grunn/og/hjelpestonad/oppdrag/konsistensavstemming).

```text
KonsistensavstemmingService.opprettTask(transaksjonId, triggerTid)
  └─ LagKonsistensavstemmingsplanTask
       └─ StartKonsistensavstemmingTask
            ├─ ForberedKonsistensavstemmingBatchTask (batch 1)
            │    └─ SendKonsistensavstemmingBatchTask
            ├─ ForberedKonsistensavstemmingBatchTask (batch 2)
            │    └─ SendKonsistensavstemmingBatchTask
            └─ ...
                 └─ AvsluttKonsistensavstemmingTask når alle batcher er fullført
```

1. **Lag planen.** Servicen velger siste oppdrag per fagsak før et skjæringstidspunkt fra databasen.
   Den stopper hvis noen av disse oppdragene har uavklart status. Behandlings-ID-ene fordeles i
   batcher på maksimalt 500. Statusrader opprettes for kjøringen og hver batch, og planen lagres
   som payload til start-tasken. Koden forutsetter at iverksetting er stanset under uttrekket;
   metoden stanser ikke iverksetting selv.
2. **Send startmeldingen.** Start-tasken sender en tom forespørsel med `sendStartmelding = true`,
   markerer kjøringen som `STARTET` og oppretter en forberedelses-task per batch.
3. **Forbered batchen.** Servicen henter oppdragene for de valgte behandlings-ID-ene og bygger
   avstemmingsgrunnlaget. Den finner ikke siste behandling på nytt. En batch med data markeres
   som `KLARGJORT`, og det ferdige grunnlaget lagres som payload til sende-tasken.
4. **Send batchen.** Sende-tasken bruker grunnlaget i payloaden og markerer batchen som `FULLFØRT`
   etter vellykket svar. Batchen som fullfører sist, oppretter avslutnings-tasken.
5. **Avslutt.** Avslutnings-tasken kontrollerer at alle batcher er fullført, sender en tom forespørsel
   med `sendAvsluttmelding = true` og markerer kjøringen som `FULLFØRT`.

En batch uten avstemmingsoppdrag fullføres under forberedelsen uten datasending. En plan uten batcher
går direkte fra start til avslutning. Begge tilfellene sender fortsatt start- og avsluttmelding.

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
| Utvalg | Start-tasken finner siste iverksatte behandlinger på løpende fagsaker etter startmeldingen | En egen plan-task velger siste oppdrag per fagsak før startmeldingen |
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
utfallet undersøkes før manuell omkjøring. Sende-tasken beholder det ferdige grunnlaget i payloaden,
slik at en omkjøring ikke bygger det på nytt.

Statuskontrollene hopper over steg som er registrert som fullført. De garanterer ikke mot dobbel
sending hvis prosessen krasjer etter at mottakeren har mottatt data, men før lokal fullføring er
lagret. Taskmotorens `Reaper` kan også gjenopprette tasker etter krasj uavhengig av `maxAntallFeil`.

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
