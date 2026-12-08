# ADR-0021: Institusjonsopphold fra INST2 som faktagrunnlag

**Dato:** 2026-12-01
**Status:** Foreslått
**Beslutningstakere:** Teamet som forvalter grunn- og hjelpestønad

## Kontekst

Etter folketrygdloven § 6-8 får ikke søker grunnstønad i perioder på
institusjon, med mindre ekstrautgiftene går ut over det institusjonen dekker.
Saksbehandler må derfor vite om søker har vært på institusjon før
ekstrautgiftene settes. Vilkåret institusjon er tatt ut av løsningen inntil videre
(ADR-0006, `.scratch/sats-og-trygdetid/issues/17-avklar-institusjon-sammen-med-ekstrautgiftene.md`).

Institusjonsoppholdene ligger i INST2, som team-rocket eier. Appen `inst2-q2`
har pre-autorisert `grunn-og-hjelpestonad` i dev
([navikt/institusjon#1716](https://github.com/navikt/institusjon/pull/1716)).
Prod er ikke bestilt.

Opplysningene er helseopplysninger (helseinstitusjon, dagpasient,
heldøgnpasient) og opplysninger om straffbare forhold (fengsel, soningsfange,
varetekt), jf. personvernforordningen artikkel 9 og 10.

## Beslutning

Vi henter institusjonsoppholdene fra INST2 og viser dem som faktagrunnlag ved
vilkåret nødvendige ekstrautgifter. Vi lager ikke et eget vilkår for § 6-8 nå.

1. **Kall.** `POST /api/v1/person/institusjonsopphold/soek` mot
   `inst2-q2.dev-fss-pub.nais.io`, med body `{"personident": …}` og headerne
   `Nav-Formaal: GrunnOgHjelp` og `Nav-Consumer-Id: grunn-og-hjelpestonad`.
   Vi sender ikke `Med-Institusjonsinformasjon`.
2. **Maskintoken.** Vi bruker client_credentials via Texas. Endepunktet i
   INST2 krever rollen `access_as_application` og avviser OBO-token.
3. **Lagring.** Vi lagrer oppholdene per behandling, som ADR-0007 beskriver:
   én rad i `faktagrunnlag_henting` med kilde `INST2`, og oppholdene i
   `faktagrunnlag_inst2_institusjonsopphold`. Kodene lagres som tekst, uten
   CHECK, fordi gamle INST-data kan ha koder som ikke står i kodeverket.
4. **Alle opphold.** Vi lagrer og viser alle oppholdene INST2 returnerer,
   uten tidsgrense. Saksbehandler skal kunne vurdere § 6-8 sammen med
   ekstrautgiftene, og ekstrautgiftsperiodene kan ligge langt tilbake i tid.
   Behandlingen har heller ingen egen periode å avgrense mot.
5. **INST2 nede stopper ikke opprettelsen.** Dette avviker fra punkt 6 i
   ADR-0007. Behandlingen opprettes og lagres først. Etterpå, utenfor
   transaksjonen, henter `BehandlingController` oppholdene. Feiler INST2,
   logger vi en advarsel med behandlings-ID og lagrer ingenting.
   Saksbehandler ser «Institusjonsopphold er ikke hentet fra INST2. Du må vurdere
   vilkåret manuelt.» og kan hente på nytt. Behandlinger som er eldre enn
   integrasjonen, viser det samme.
6. **Visning.** Har søker opphold, står tabellen til venstre for vilkåret på
   brede skjermer og over det på smale. Ellers står grunnlaget over vilkåret i
   full bredde, fordi innholdet er kort: lasting, feilmelding, «ikke hentet»
   eller «Søker har ingen institusjonsopphold i INST2.» med tidspunktet for
   hentingen. Feilmeldinger blir da vanskeligere å overse, og saksbehandler
   kan hente på nytt hvis et opphold er registrert i INST2 senere.
   Saksbehandler, beslutter og lesetilgang ser oppholdene. Bare ansvarlig
   saksbehandler kan hente på nytt, og bare mens behandlingen kan redigeres.

### Felt vi lagrer

| Felt fra INST2 | Hvorfor |
|---|---|
| `oppholdId` | Skiller oppholdene fra hverandre. Vises ikke. |
| `institusjonstype` | Hva slags institusjon: alders- og sykehjem, fengsel, helseinstitusjon eller barnevern |
| `kategori` | Hva slags opphold, for eksempel dagpasient, heldøgnpasient eller soningsfange |
| `varighet` | Kortvarig, langvarig eller ubestemt |
| `startdato` | Når oppholdet startet |
| `faktiskSluttdato` | Når oppholdet sluttet. Mangler den, pågår oppholdet. |
| `forventetSluttdato` | Når oppholdet etter planen skal slutte |
| `forventetGjenopptagelsesdato` | Når søker skal tilbake etter et straffavbrudd |
| `tilleggsinformasjon` | Fast kodeverk, for eksempel `Straffavbrudd` og `Dødsfall`. Ikke fritekst. |
| `kilde` | Hvem som registrerte oppholdet: saksbehandler i INST2, Kriminalomsorgen eller institusjonen |
| `endringstidspunkt` | Når oppholdet sist ble endret i INST2 |

### Felt vi ikke lagrer

| Felt fra INST2 | Hvorfor ikke |
|---|---|
| `instnr` | Institusjonsnummeret sier saksbehandler lite uten navnet på institusjonen |
| `endretAv` | NAV-ident eller systemnavn, avkortet til 19 tegn. Vi trenger ikke vite hvilken ansatt som endret oppholdet. |
| `overfoert` | Ingen skriver til feltet lenger. Det har bare gamle data. |
| `tssEksternId` | Utgått i INST2 |
| `organisasjonsnummer`, `institusjonsnavn`, `avdelingsnavn` | Alltid tomme uten `Med-Institusjonsinformasjon` |

## Alternativer vurdert

### Alternativ A: Hente med `Med-Institusjonsinformasjon=true`

- **Fordeler:** Saksbehandler ser navnet på institusjonen.
- **Ulemper:** Vi lagrer flere opplysninger enn vi trenger, og INST2 slår opp
  i Ereg for hvert kall. Typen og kategorien er nok til å se om § 6-8 kan
  gjelde.

### Alternativ B: Hente i samme transaksjon som behandlingen opprettes, som PDL

- **Fordeler:** Følger ADR-0007, og alle nye behandlinger har grunnlag fra
  INST2.
- **Ulemper:** Er INST2 nede, kan ingen behandlinger opprettes. Kallet holder
  også en databasetilkobling i opptil 15 sekunder. Saksbehandler kan vurdere
  institusjon manuelt, så det er bedre å la opprettelsen gå gjennom.

### Alternativ C: Bare lagre opphold fra en viss dato

- **Fordeler:** Mindre lagring av helse- og straffeopplysninger.
- **Ulemper:** Behandlingen har ingen periode å avgrense mot, og
  ekstrautgiftene kan gjelde lang tid tilbake. Saksbehandler kan da gå glipp
  av opphold som betyr noe for § 6-8.

## Nav-spesifikke vurderinger

### Sikkerhet og personvern

- INST2 sjekker ikke tilgang per person når kallet kommer med maskintoken. Vi
  sjekker derfor tilgang mot tilgangsmaskinen før hvert kall og hver visning:
  `validerTilgangTilFagsak` før opprettelse og `validerTilgangTilBehandling`
  på de to nye endepunktene.
- Vi kaller INST2 bare når en saksbehandler har startet handlingen. Skal et
  system eller en batchjobb kalle INST2 senere, må tilgangen vurderes på nytt.
- Personidenten kommer fra fagsaken (`hentAktivIdent`), aldri fra requesten.
- Vanlig logg får bare tjeneste, status og behandlings-ID. Svaret fra INST2
  ved feil går bare til `secureLogger`.
- GET-endepunktet svarer med `Cache-Control: no-store`. Frontend holder
  opplysningene bare i minnet.
- `Nav-Formaal` gjør at INST2 logger oppslaget med riktig formål.
- Behandlingsgrunnlaget er registrert i Behandlingskatalogen
  (GRUNN_OG_HJELPESTOENAD), med hjemmel i § 6-8.
- Vi auditlogger ikke oppslagene ennå. Se ADR-0009.

## Konsekvenser

### Positive

- Saksbehandler ser institusjonsoppholdene der ekstrautgiftene settes.
- En feil i INST2 stopper ikke saksbehandlingen.

### Negative

- Noen behandlinger har ikke grunnlag fra INST2, og resten av løsningen må
  håndtere det. I dag gjelder det bare visningen.
- Vi lagrer helse- og straffeopplysninger for hele historikken til søker.

### Risiko

- Saksbehandler kan overse feilmeldingen og vurdere ekstrautgiftene uten å
  sjekke institusjon.
- INST2 sorterer ikke svaret, og gamle data kan ha ukjente koder. Backend
  sorterer, og frontend viser ukjente koder som de er.

## Aksjonspunkter

- [ ] Godkjenn eller forkast ADR-en i teamet.
- [ ] Bestill prod-tilgang hos team-rocket (`cluster: prod-gcp`, lenke til
      Behandlingskatalogen) og legg til prod-verdier for `integrasjoner.inst2`.
- [ ] Auditlogg oppslagene før prod, sammen med resten av sak (ADR-0009).
- [ ] Oppdater personvernkonsekvensvurderingen (PVK) med opplysningene fra INST2.
- [ ] Avklar hvor lenge faktagrunnlaget skal lagres, og hvordan det slettes.
      Gjelder alt faktagrunnlag, ikke bare INST2.
