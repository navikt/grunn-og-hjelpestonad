# 13: Vedtaket sjekkes mot tilkjent ytelse

**What to build:** Saksbehandler velger fortsatt resultatet i vedtaket, men i en førstegangsbehandling stopper backend et resultat som ikke stemmer med tilkjent ytelse. Feltene fra barnetilsyn er borte fra vedtaket. Se ADR-0014 under «Vedtaket sjekkes mot tilkjent ytelse».

**Blocked by:** 10

**Status:** resolved

Spec: [spec.md](../spec.md)

- [x] Beløpsperiodene fra barnetilsyn, med utgifter og barn, er fjernet fra vedtaket, API-et og frontend. Kode som bare de brukte, er slettet.
- [x] I en førstegangsbehandling gir `INNVILGET` uten noen måned med rett en funksjonell feil.
- [x] I en førstegangsbehandling gir `AVSLÅTT` med minst én måned med rett en funksjonell feil.
- [x] Revurderinger sjekkes ikke ennå. En kommentar viser til spec-en.
- [x] Testene for vedtak dekker de fire kombinasjonene av resultat og tilkjent ytelse i en førstegangsbehandling.
- [x] API-klienten er generert på nytt, og `npx tsc` passerer.

## Comments

**2026-11-28:** Kriteriet om at 0 kr ved trygdetid 0/40 regnes som en måned med rett, er fjernet. Øvrige kriterier er implementert i `Vedtak.kt`, `VedtakService.kt` og `VedtakServiceTest.kt` (kommentaren i `VedtakService` viser til ADR-0020). Satt til `resolved`.
