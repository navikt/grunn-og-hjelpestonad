# Grunnstønad

Saksbehandling av grunnstønad etter folketrygdloven kapittel 6: fra
faktagrunnlag, via vilkår, til tilkjent ytelse. Alt periodiseres.

## Faktagrunnlag

**Faktagrunnlag**:
Opplysninger fra søker, registre eller fagpersoner som saksbehandler vurderer vilkårene ut fra. Kan komme før eller underveis i behandlingen.
_Avoid_: Behandlingsgrunnlag, grunnlagsdata, grunnlag (alene), saksopplysninger

**Legeerklæring**:
Erklæring fra lege eller spesialist om søkers diagnose. Kommer med søknaden, ved innhenting eller ved ettersending.

**Ettersending**:
Dokumenter som mangler i søknaden, og som saksbehandler ber søker om å sende inn underveis i behandlingen.

**Innhenting**:
At Nav henter opplysninger fra andre enn søker, enten fra registre eller fra lege, spesialist eller medisinsk ekspert.
_Avoid_: Ettersending (for opplysninger som ikke kommer fra søker)

**Unntaksperiode for medlemskap**:
En periode i medlemskapsregisteret der søker er medlem eller ikke medlem av folketrygden på et annet grunnlag enn bosted i Norge. At søker ikke har noen unntaksperioder for medlemskap, betyr ikke at søker ikke er medlem.

**Trygdedekning**:
Hvilke kapitler i folketrygdloven en unntaksperiode for medlemskap gir rett til ytelser etter. Bare trygdedekning som omfatter kapittel 6, gir medlemskap for grunnstønad.
_Avoid_: Dekningsgrad

**Medlemskapsperiode**:
En periode der saksbehandler har vurdert om søker er medlem av folketrygden, etter nasjonale regler eller EØS-reglene. Medlemskapsperiodene er vurderingen av vilkåret medlemskap og dekker hele tidslinjen.

**Forslag til medlemskapsperioder**:
En tidslinje som systemet utleder fra faktagrunnlaget for medlemskap. Hver periode har enten en foreslått vurdering, eller en grunn til at saksbehandler må vurdere den manuelt. Det blir til medlemskapsperioder først når saksbehandler godtar det.
_Avoid_: Automatisk vurdering, maskinell vurdering, aksjonspunkt

**Institusjonsopphold**:
Et opphold på institusjon som INST2 har registrert, for eksempel på sykehjem, helseinstitusjon eller i fengsel. Vises som faktagrunnlag ved nødvendige ekstrautgifter, så saksbehandler kan vurdere § 6-8. Se ADR-0021.

## Vilkår og trygdetid

**Vilkår**:
De fire forholdene som vurderes ja eller nei per periode i en behandling: medlemskap, diagnose, nødvendige ekstrautgifter og institusjon. Fag regner også trygdetid som et vilkår, men det gjør ikke løsningen. Institusjon er tatt ut av løsningen inntil videre, se ADR-0006.

**Inngangsvilkår**:
Vilkårene uten skjønn, medlemskap og diagnose, som vurderes først. De andre vilkårene og trygdetiden vurderes bare i perioder der begge er oppfylt.

**Periode med oppfylte inngangsvilkår**:
En periode der både medlemskap og diagnose er oppfylt.

**Nødvendige ekstrautgifter**:
Vilkåret som avgjør om søker har rett i en periode med oppfylte inngangsvilkår, og i så fall hvilken sats. Er ekstrautgiftene under laveste sats, er vilkåret ikke oppfylt, jf. § 6-3 tredje ledd. Saksbehandler setter satsen selv og registrerer ekstrautgiftene i perioden, se ADR-0016.

**Ekstrautgift**:
En nødvendig ekstrautgift i en periode: én hjemmelbokstav og diagnosene som gir utgiften. En periode har høyst én ekstrautgift per hjemmelbokstav. Beløpet lagres ikke. Tilsvarer en utgiftspost uten beløp hvis løsningen går over til utgiftsposter.
_Avoid_: Utgiftspost (den har beløp), formål

**Hjemmelbokstav**:
Bokstaven i folketrygdloven § 6-3 første ledd som sier hva en nødvendig ekstrautgift går til: a) drift av tekniske hjelpemidler, b) transport, herunder drift av egen bil, c) hold av førerhund, f) fordyret kosthold, g) slitasje på klær og sengetøy og h) hold av servicehund. Bokstav d (telefon) og e (proteser, støttebandasje o.l.) gir ikke grunnstønad i nye tilfeller fra 1. januar 2020.
_Avoid_: Formål (alene), utgiftstype

**Standardsats**:
En sats som enkelte diagnoser gir uten individuell prøving av ekstrautgiftene, fordi personer med diagnosen regnes som en ensartet gruppe med like høye ekstrautgifter. Et eksempel er fordyret kosthold ved cøliaki. Diagnosene, aldersgrensene og satsene står i [rundskrivet til § 6-3](https://lovdata.no/nav/rundskriv/r06-00). En standardsats legges sammen med andre godkjente ekstrautgifter når satsen fastsettes.
_Avoid_: Fast sats, direkte plassert sats

**Trygdetid**:
Søkers trygdetid per periode, som et helt antall år fra 0 til 40, og kilden alderspensjon, uføretrygd eller ingen. Tallet hentes fra alderspensjonen eller uføretrygden. Kilden ingen betyr at stønaden ikke reduseres, og tallet er da alltid 40. Ikke et vilkår: den har ingen ja/nei-vurdering, kan ikke gi avslag og reduserer bare tilkjent ytelse etter § 6-6. Har samme livsløp som vilkårene, med periode, begrunnelse og endringshistorikk.
_Avoid_: Trygdetidsvilkår, vilkåret trygdetid, teller

**Trygdetidsbrøk**:
Brøken trygdetid i år / 40 fra søkers alderspensjon eller uføretrygd. Er 40/40 når søker ikke har noen av dem. Kan ikke skjønnsvurderes.

## Behandling

**Behandlingssteg**:
Ett av stegene saksbehandler fullfører i en behandling, i fast rekkefølge: årsak, inngangsvilkår, sats og trygdetid, og vedtak og brev. Simulering hører til vedtak og brev.
_Avoid_: Fane, side

**Gjeldende steg**:
Steget saksbehandler skal fullføre nå. Alle steg før det er fullført. Saksbehandler kan endre tidligere steg, men ikke senere steg. En endring flytter behandlingen tilbake til steget som ble endret.
_Avoid_: Aktivt steg, fremdrift

**Migrering**:
At en løpende sak flyttes fra Infotrygd til ny løsning, slik at Infotrygd slutter å utbetale og ny løsning overtar utbetalingen fra måneden etter migreringen. Kan startes av saksbehandler, av forvalter eller maskinelt for personer som er klare til å migreres. Skjer uten vedtaksbrev og uten beslutter, som i EF. Endrer ikke hva stønadsmottaker får utbetalt.
_Avoid_: Konvertering, overføring

**Førstegangsvedtak**:
Vedtaket i Infotrygd som innvilget en stønad første gang, merket med endringskode `F`. Hører til Infotrygds modell. Kan gi grunnlag for en **Migrering**, men er ikke en behandling i ny løsning.
_Avoid_: Førstegangsbehandling (det er den første behandlingen i en sak i ny løsning)

**Migreringsbehandling**:
Behandlingen med årsak `MIGRERING` som overtar utbetalingen fra Infotrygd. Fagsaken har ikke hatt utbetaling i ny løsning før. Vilkårene er satt til oppfylt av systemet og er ikke vurdert av noen.

**Migrert sak**:
En sak med en migreringsbehandling.

**Startmåned**:
Den første måneden ny løsning eier utbetalingen for en sak. Er den tidligste av første andel og forrige behandlings startmåned. En vanlig revurdering kan flytte den bakover og ta over måneder Infotrygd har utbetalt for. Tilsvarer `startdato` i EF.
_Avoid_: Migreringsdato, startdato, migrert fra og med

## Utfall

**Avslag**:
Vedtak om at søker ikke har rett i noen av månedene det er søkt om.
_Avoid_: Opphør (når søker ikke har hatt en løpende ytelse)

**Opphør**:
Vedtak om at en løpende rett til grunnstønad faller bort fra en gitt måned, slik at utbetalingen må stoppes fra den måneden.
_Avoid_: Avslag (når søker har hatt en løpende ytelse)

**Sats**:
Ett av seks nivåer for grunnstønad, sats 1 til 6, bestemt av de nødvendige ekstrautgiftene i en periode. Ekstrautgifter under laveste sats gir ikke rett.
_Avoid_: Sats om kronebeløpet (det er satsbeløpet)

**Satsbeløp**:
Månedsbeløpet Stortinget har fastsatt for en sats i en gitt periode. Satsbeløpet for samme sats endres over tid, vanligvis fra 1. januar.
_Avoid_: Årsbeløp delt på 12

**Tilkjent ytelse**:
Beløpet søker har rett til per måned: satsbeløpet redusert med trygdetidsbrøken, uten avrunding.
_Avoid_: Utbetalt beløp (det er beløpet etter avrunding)

## Utbetaling

**Utbetalingsbeløp**:
Tilkjent ytelse avrundet til nærmeste hele krone, jf. § 22-11. Det er beløpet som faktisk utbetales.
_Avoid_: Tilkjent ytelse, sats

**Utbetalingsandel**:
En periode med samme utbetalingsbeløp, slik den sendes til Oppdrag.
_Avoid_: Andel tilkjent ytelse, utbetalingsperiode

**Infotrygd-beløp**:
Månedsbeløpet for grunnstønad som Infotrygd har vedtatt for en måned. Er det samme som Oppdrag utbetaler, til ny løsning endrer det.
_Avoid_: Utbetalt beløp, beløp fra Infotrygd

**Simulering**:
Svaret fra Oppdrag på hva et utbetalingsoppdrag vil gi, før det sendes. Lagres per behandling og oppsummeres per måned, se ADR-0018.
_Avoid_: Beregning (det er tilkjent ytelse)

**Feilutbetaling**:
Beløp som allerede er utbetalt for en måned, men som bruker ikke har rett til etter denne behandlingen.
_Avoid_: Tilbakekreving (det er saken som eventuelt kommer etterpå)

**Etterbetaling**:
Beløp bruker har rett til for måneder som har forfalt, men som ikke er utbetalt.
_Avoid_: Neste utbetaling

**Neste utbetaling**:
Den første måneden i simuleringen som ikke er utbetalt ennå og ikke har feilutbetaling.
_Avoid_: Etterbetaling

**Manuell postering**:
En postering økonomi har lagt inn for hånd i Oppdrag. Kjennes igjen på fagområdekoden (MIT28, MIT29 og MGHTB).
_Avoid_: Korrigering
