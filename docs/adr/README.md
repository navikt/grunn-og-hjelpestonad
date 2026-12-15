# Arkitekturbeslutninger

Denne katalogen inneholder Architecture Decision Records (ADR-er) for tekniske
valg som påvirker arkitektur, sikkerhet, plattform eller vedlikehold over tid.
Hver ADR beskriver én beslutning og skal ikke endres etter at den er erstattet,
utover å oppdatere status og lenke til den nye ADR-en.

## Statuser

- **Foreslått:** Beslutningen er til vurdering.
- **Godkjent:** Beslutningen gjelder for løsningen.
- **Forkastet:** Forslaget ble ikke valgt.
- **Erstattet:** En nyere ADR har overtatt.

## Beslutninger

| ADR | Tittel | Status |
|-----|--------|--------|
| [ADR-0001](ADR-0001-restclient-for-utgaaende-http-kall.md) | RestClient for utgående HTTP-kall | Godkjent |
| [ADR-0002](ADR-0002-openapi-basert-generering-av-frontend-typer.md) | OpenAPI-basert generering av frontend-typer | Godkjent |
| [ADR-0003](ADR-0003-vilkaarsmodell-for-grunnstoenad.md) | Vilkårsmodell for grunnstønad | Delvis erstattet av ADR-0006 |
| [ADR-0004](ADR-0004-vilkaarssteg-utleder-perioder-med-rett.md) | Vilkårssteget fullføres i backend og utleder perioder med rett | Delvis erstattet av ADR-0006 |
| [ADR-0005](ADR-0005-perioder-fra-infotrygd.md) | Perioder fra Infotrygd | Erstattet av `/stonader` |
| [ADR-0006](ADR-0006-fem-vilkaar-med-inngangsvilkaar-som-foerste-steg.md) | Fem vilkår, med inngangsvilkår som første steg | Foreslått, ekstrautgifter erstattet av ADR-0016 |
| [ADR-0007](ADR-0007-faktagrunnlag-per-kilde-med-minst-mulig-endring.md) | Faktagrunnlag per kilde, med minst mulig endring | Foreslått, punkt 6 gjelder ikke INST2, se ADR-0021 |
| [ADR-0008](ADR-0008-deterministisk-logikk-utenfor-spring.md) | Deterministisk logikk utenfor Spring | Foreslått |
| [ADR-0009](ADR-0009-tilgangskontroll-mot-person.md) | Tilgangskontroll mot person via tilgangsmaskinen | Akseptert |
| [ADR-0010](ADR-0010-historiske-evalueringsdata-fra-infotrygd.md) | Historiske evalueringsdata fra Infotrygd kobles på person og måned | Foreslått |
| [ADR-0011](ADR-0011-avrunding-og-utbetalingsgrunnlag-hoerer-til-oppdrag.md) | Avrunding og utbetalingsgrunnlag hører til oppdrag | Foreslått, migrering erstattet av ADR-0013 |
| [ADR-0012](ADR-0012-arv-og-gjeldende-perioder-fra-infotrygd.md) | Arv og gjeldende perioder fra Infotrygd | Foreslått |
| [ADR-0013](ADR-0013-migrering-fra-infotrygd-som-i-ef.md) | Migrering fra Infotrygd som i EF | Foreslått |
| [ADR-0014](ADR-0014-tilkjent-ytelse-fra-ekstrautgifter-og-trygdetid.md) | Steg 2 regner ut tilkjent ytelse fra ekstrautgifter og trygdetid | Foreslått |
| [ADR-0015](ADR-0015-sperre-adressebeskyttelse-i-dev.md) | Sperre adressebeskyttelse og skjerming for Infotrygd i dev | Foreslått |
| [ADR-0016](ADR-0016-ekstrautgifter-som-sats-med-kobling.md) | Ekstrautgifter som sats med kobling (B), med vei til D | Foreslått |
| [ADR-0017](ADR-0017-backend-eier-naavaerende-steg.md) | Backend eier gjeldende steg i behandlingen | Foreslått |
| [ADR-0019](ADR-0019-grensesnittavstemming-som-i-ba.md) | Grensesnittavstemming følger BA-mønsteret | Godkjent |
| [ADR-0020](ADR-0020-vedtakslagring-for-foerstegangsbehandling.md) | Vedtakslagring avgrenses til førstegangsbehandling | Godkjent |
| [ADR-0021](ADR-0021-institusjonsopphold-fra-inst2-som-faktagrunnlag.md) | Institusjonsopphold fra INST2 som faktagrunnlag | Foreslått |
| [ADR-0022](ADR-0022-iverksetting-som-taskkjede.md) | Iverksetting som en kjede av tasker | Foreslått |
| [ADR-0023](ADR-0023-institusjonsopphold-hendelser-gir-oppgave.md) | Hendelser om institusjonsopphold gir oppgave om å vurdere konsekvens for ytelse | Foreslått |
| [ADR-0024](ADR-0024-doedsfallshendelser-fra-pdl-gir-oppgave.md) | Dødsfallshendelser fra PDL gir oppgave om å vurdere konsekvens for ytelse | Foreslått |
