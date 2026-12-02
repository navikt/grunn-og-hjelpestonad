# 18: Beslutter kan lese vilkårene

**What to build:** Beslutter kan hente vurderingene av alle vilkårene i totrinnskontrollen. I dag krever hele kontrolleren for hvert vilkår rollen saksbehandler, også `GET`. Lagring og sletting skal fortsatt kreve saksbehandler.

**Blocked by:** None (can start immediately)

**Status:** needs-triage

Gjelder medlemskap, diagnose og nødvendige ekstrautgifter, og trygdetid når den kommer (ticket 08).

- [x] `GET` på `/api/behandling/{behandlingId}/vilkar/*` tillater rollen beslutter i tillegg til saksbehandler.
- [x] `POST` og `DELETE` krever fortsatt saksbehandler.
- [x] Hver metode kaller fortsatt `validerTilgangTilBehandling`.
- [x] Registeret som sjekker tilgangskontroll på endepunkter, er oppdatert.
- [ ] Beslutter ser vilkårene i lesevisning i frontend.

## Comments

- `@PreAuthorize("hasRole('SAKSBEHANDLER') or hasRole('BESLUTTER')")` står på hver lesemetode. Klassen krever fortsatt `SAKSBEHANDLER`, så nye metoder er lukket for beslutter til noen åpner dem.
- I tillegg til vilkårene er disse åpnet for beslutter, fordi skjermbildene for vilkår og trygdetid henter dem: `GET /trygdetid`, `GET /inngangsvilkar/perioder`, `GET /faktagrunnlag/pdl/medlemskap` og `/falsk-identitet`, `GET /api/arsak/{behandlingId}`, `POST /api/oppgave/ansvarlig-saksbehandler` og `GET /api/beslutter/totrinnskontroll-status/{behandlingId}`.
- `EndepunktRegisterTest` evaluerer `@PreAuthorize` per handler for en bruker som bare har rollen beslutter. Listen `BESLUTTER_SLIPPER_INN` må stemme med resultatet. Testen krever også at beslutter slipper inn på alle `GET` under `/vilkar/` og `/trygdetid`, og på ingen av de andre metodene der. `VilkårBeslutterTilgangTest` og `TrygdetidControllerTest` sjekker det samme over HTTP med ekte method security.
- Frontend er bare endret for de nye stiene til behandlingen. Siden låses i lesevisning når status er `FATTER_VEDTAK`, og vilkårskomponentene skjuler da redigering og sletting.
- `POST /api/behandling/hent` og `POST /api/behandling/hentBehandlinger` er nå `GET /api/behandling/{behandlingId}` og `GET /api/behandling/fagsak/{fagsakId}`, og begge er åpnet for beslutter. De var lesinger uten sideeffekter med bare UUID-er i bodyen, og ingen ADR forklarte hvorfor de var `POST`. `BehandlingBeslutterTilgangTest` sjekker tilgangen over HTTP. `POST /api/oppgave/ansvarlig-saksbehandler` er fortsatt `POST`.
- Lesetilgang slipper nå inn på alt beslutter leser, også SAF-dokument som PDF, mellomlagret brev og endringshistorikk, som før bare var åpne for saksbehandler og beslutter. Diagnosevilkåret og dokumentene har helseopplysninger. Tilgangssjekken mot personen gjelder fortsatt. Lesetilgang slipper ikke inn på beslutterens handlinger (`lagBrevTask` og de to i `IverksettVedtaksbrevController`). `EndepunktRegisterTest` utleder listen for lesetilgang fra listen for beslutter minus disse handlingene.
- `POST /api/beslutter/beslutt-vedtak` krever også rollen saksbehandler. En ren beslutter kan dermed ikke beslutte. Det er utenfor denne ticketen.
- «Neste» på inngangsvilkår kaller `fullførInngangsvilkår` også i lesevisning, så beslutter får en feil i stedet for å gå til neste fane. Sats og trygdetid navigerer bare når siden er i lesevisning. Ikke rettet her.
- Lesevisningen er ikke sjekket i nettleser.
