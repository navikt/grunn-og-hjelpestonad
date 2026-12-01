# 11: Tilkjent ytelse slettes når et vilkår eller trygdetiden endres

**What to build:** En utdatert beregning kan ikke gå videre. Når saksbehandler lagrer eller sletter en periode for et vilkår eller for trygdetid, slettes tilkjent ytelse for behandlingen. Simulering og innvilgelse stopper med beskjed om å fullføre steg 2. Se ADR-0014 under «Tilkjent ytelse slettes når et vilkår eller trygdetiden endres».

**Blocked by:** 10

**Status:** resolved

Spec: [spec.md](../spec.md)

- [x] Servicen for fellesdelen fra ticket 02 sletter tilkjent ytelse for behandlingen i samme transaksjon når en periode lagres eller slettes. Slettingen ligger i fellesdelen, ikke i `VilkårPeriodeService`, så den gjelder medlemskap, diagnose, ekstrautgifter og trygdetid.
- [x] Kopiering til ny behandling sletter ikke tilkjent ytelse i forrige behandling.
- [ ] Simulering uten tilkjent ytelse gir en funksjonell feil om å fullføre steget «Sats og trygdetid».
- [x] Et vedtak om innvilgelse uten tilkjent ytelse gir samme feil. Et vedtak om avslag krever ikke tilkjent ytelse.
- [ ] Frontend viser feilen og lenker til steg 2.
- [x] Servicetestene for vilkårene og for trygdetid sjekker at tilkjent ytelse slettes ved lagring og sletting.

## Comments

**2026-11-28:** Lukket som `resolved`. Stegstyringen i ticket 22 (ADR-0017) erstatter behovet for egen feilvisning ved slettet tilkjent ytelse. Fjerning av slettingen og gjenstående opprydding fra ticket 11 og 22 er flyttet til [ticket 25](25-fjern-sletting-av-tilkjent-ytelse-og-rydd-stegstyring.md).
