import React, { useState, type FormEvent } from "react";
import {
  Alert,
  BodyShort,
  Box,
  Button,
  Heading,
  Select,
  TextField,
  VStack,
} from "@navikt/ds-react";
import { useRouteLoaderData } from "react-router";
import type { Oppsett } from "~/server/types";
import { Side } from "~/komponenter/layout/Side";
import { useManuellMigrering } from "~/hooks/useManuellMigrering";
import {
  HJEMMELBOKSTAVER,
  lagManuellMigreringRequest,
  SATSER,
  type Hjemmelbokstav,
  type ManuellMigreringSkjema,
  type Sats,
} from "~/komponenter/migrering/manuellMigreringRequest";

export function meta() {
  return [{ title: "Manuell migrering" }];
}

const TOMT_SKJEMA: ManuellMigreringSkjema = {
  personident: "",
  diagnosekode: "",
  sats: "",
  trygdetidIÅr: "",
  hjemmelbokstav: "",
};

export default function ManuellMigrering() {
  const { env } = useRouteLoaderData<Oppsett>("root") || {};
  const [skjema, settSkjema] = useState<ManuellMigreringSkjema>(TOMT_SKJEMA);
  const { opprett, oppretter, feilmelding, settFeilmelding } = useManuellMigrering();

  const oppdater = <K extends keyof ManuellMigreringSkjema>(
    felt: K,
    verdi: ManuellMigreringSkjema[K]
  ) => settSkjema((forrige) => ({ ...forrige, [felt]: verdi }));

  const håndterSubmit = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const resultat = lagManuellMigreringRequest(skjema);
    if (resultat.feilmelding !== undefined) {
      settFeilmelding(resultat.feilmelding);
      return;
    }
    await opprett(resultat.request);
  };

  const erDevEllerLokalt = env === "lokalt" || env === "development";

  return (
    <Box flexGrow="1" minHeight="0" overflowY="auto">
      <Side>
        <VStack gap="space-16" style={{ maxWidth: "32rem" }}>
          <Heading level="1" size="large">
            Manuell migrering
          </Heading>

          {!erDevEllerLokalt ? (
            <Alert variant="info">Manuell migrering finnes bare i dev og lokalt.</Alert>
          ) : (
            <>
              <BodyShort>
                Oppretter en migreringsbehandling med kravdato første dag i denne måneden. Du kan
                opprette behandlingen med bare fødselsnummer og fylle ut resten i behandlingen. Hvis
                du vil at behandlingen skal kunne iverksettes automatisk, må du fylle ut alle
                feltene. Da sendes den til Oppdrag uten simulering, totrinnskontroll og vedtaksbrev
                hvis den gir utbetaling neste måned.
              </BodyShort>

              <form onSubmit={håndterSubmit}>
                <VStack gap="space-16">
                  <TextField
                    label="Fødselsnummer"
                    value={skjema.personident}
                    onChange={(e) => oppdater("personident", e.target.value)}
                    autoComplete="off"
                    inputMode="numeric"
                  />
                  <TextField
                    label="Diagnosekode (valgfritt)"
                    description="ICD-10, for eksempel K900."
                    value={skjema.diagnosekode}
                    onChange={(e) => oppdater("diagnosekode", e.target.value)}
                    autoComplete="off"
                  />
                  <Select
                    label="Sats (valgfritt)"
                    description="Krever diagnose og hjemmelbokstav."
                    value={skjema.sats}
                    onChange={(e) => oppdater("sats", e.target.value as Sats | "")}
                  >
                    <option value="">Ikke valgt</option>
                    {SATSER.map((sats) => (
                      <option key={sats} value={sats}>
                        Sats {sats.replace("SATS_", "")}
                      </option>
                    ))}
                  </Select>
                  <Select
                    label="Hjemmelbokstav (valgfritt)"
                    description="Krever diagnose og sats."
                    value={skjema.hjemmelbokstav}
                    onChange={(e) =>
                      oppdater("hjemmelbokstav", e.target.value as Hjemmelbokstav | "")
                    }
                  >
                    <option value="">Ikke valgt</option>
                    {HJEMMELBOKSTAVER.map((hjemmelbokstav) => (
                      <option key={hjemmelbokstav} value={hjemmelbokstav}>
                        {hjemmelbokstav.toLowerCase()}
                      </option>
                    ))}
                  </Select>
                  <TextField
                    label="Trygdetid i år (valgfritt)"
                    description="Fra 0 til 40. Krever diagnose."
                    value={skjema.trygdetidIÅr}
                    onChange={(e) => oppdater("trygdetidIÅr", e.target.value)}
                    autoComplete="off"
                    inputMode="numeric"
                  />
                  <div>
                    <Button type="submit" loading={oppretter}>
                      Opprett migreringsbehandling
                    </Button>
                  </div>
                </VStack>
              </form>

              {feilmelding && <Alert variant="error">{feilmelding}</Alert>}
            </>
          )}
        </VStack>
      </Side>
    </Box>
  );
}
