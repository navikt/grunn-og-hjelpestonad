# 10: Steg 2 fullføres og lagrer tilkjent ytelse

**What to build:** Når saksbehandler trykker Neste i steg 2, regner systemet ut tilkjent ytelse med funksjonen fra ticket 09 og lagrer den. Valideringsfeil vises i `ErrorSummary`. Vedtakssteget regner ikke lenger ut tilkjent ytelse. Se ADR-0014 under «Tilkjent ytelse regnes ut og lagres når steg 2 fullføres».

**Blocked by:** 03, 09, PR 116 ([ticket 13 i migrering](../../migrering/issues/13-startmaaned-tilbake-paa-tilkjent-ytelse.md))

**Status:** resolved

Spec: [spec.md](../spec.md)

- [x] `POST /api/behandling/{behandlingId}/sats-og-trygdetid/fullfor` sjekker redigerbarhet og ansvarlig saksbehandler, henter vilkårene og trygdetiden, kaller utledningen og lagrer tilkjent ytelse.
- [x] Lagringen bruker tjenesten for beregning av tilkjent ytelse fra PR 116, med startmåned regnet ut som der. Utregningen fra barnetilsyn er erstattet av funksjonen fra ticket 09.
- [x] Servicen sletter og lagrer tilkjent ytelse på nytt i samme transaksjon, så gjentatte trykk gir samme resultat.
- [x] Når det ikke er rett i noen måned, hopper steg 1 over steg 2, se ADR-0014. I en revurdering må tilkjent ytelse uten andeler likevel lagres, slik at oppdrag stopper utbetalingen. Avgjør om fullføringen av steg 1 eller simuleringen lagrer den.
- [x] Vedtakssteget regner ikke ut tilkjent ytelse.
- [x] Valideringsfeil returneres med 400 i samme format som i steg 1, med lokal exception handler på kontrolleren.
- [x] Fullføringen sjekker på nytt at hver diagnose i ekstrautgiftene er vurdert til `JA` i hele perioden. Steg 1 kan endres etter at ekstrautgiftene er lagret, og kopieringen tar ikke med diagnoser vurdert til `NEI`. Bruk regelen i `EkstrautgifterRegler`, se ADR-0016.
- [x] Endringshistorikken får en ny endringstype for fullført sats og trygdetid, med antall andeler og datoer, uten diagnose.
- [x] Neste i steg 2 kaller endepunktet, viser feilene i `ErrorSummary`, også feilen for trygdetid som ikke har en vilkårstype, og går videre til simulering ved suksess. Knappen er deaktivert mens kallet pågår.
- [x] Testen av steg-servicen sjekker tilgang, rekkefølgen hent → utled → slett → lagre, og endringshistorikk.
- [x] Registeret som sjekker tilgangskontroll på endepunkter, er oppdatert, og API-klienten er generert på nytt.
- [x] `TilkjentYtelseUtleder.utled` gir `UtledetAndel` med `tom = null` når retten ikke har sluttdato. `AndelTilkjentYtelse.tom` og `andel_tilkjent_ytelse.tom` blir nullable i en ny Flyway-migrering. `lagUtbetalingsoppdrag` gjør `null` om til en dato før generatoren, som krever `tom`. Avklar datoen med teamet og økonomi.
- [x] `UtledningAvTilkjentYtelseFeil` gjøres om til samme format som `VilkårValideringFeil`. Feilen for trygdetid har nøkkelen `Valideringsnøkkel.Trygdetid`.

## Comments

**2026-11-15:** Ticket 09 er ferdig. Utledningen returnerer `List<UtledetAndel>` med `YearMonth` og `tom = null` for løpende rett, ikke `AndelTilkjentYtelse`. I familie-ba-sak er `stønadTom` påkrevd, men der slutter alle andeler fordi vilkåret «under 18 år» får sluttdato fra fødselsdatoen. Grunnstønad har ingen slik slutt, så vi valgte `null` i tilkjent ytelse.

**2026-11-28:** Verifisert implementert på `main` (`SatsOgTrygdetidController`, `SatsOgTrygdetidService`, `BeregnTilkjentYtelseService`, `satsOgTrygdetid.tsx`, med tester og oppføring i `EndepunktRegisterTest`) og satt til `resolved`. Avvik fra opprinnelig tekst: løpende rett uten sluttdato fylles inn med tre år frem i `BeregnAndeler.fyllInnManglendeSluttdato` (`AndelTilkjentYtelse.tom` forblir `NOT NULL`), og `EndringType.SATS_OG_TRYGDETID_FULLFØRT` registreres uten detaljer.
