import type { ManuellMigreringRequest } from "~/api/generated/types.gen";

export type Sats = NonNullable<ManuellMigreringRequest["sats"]>;
export type Hjemmelbokstav = NonNullable<ManuellMigreringRequest["hjemmelbokstav"]>;

export const SATSER: Sats[] = ["SATS_1", "SATS_2", "SATS_3", "SATS_4", "SATS_5", "SATS_6"];
export const HJEMMELBOKSTAVER: Hjemmelbokstav[] = ["A", "B", "C", "D", "E", "F", "G", "H"];

export interface ManuellMigreringSkjema {
  personident: string;
  diagnosekode: string;
  sats: Sats | "";
  trygdetidIÅr: string;
  hjemmelbokstav: Hjemmelbokstav | "";
}

export type ManuellMigreringRequestResultat =
  | { request: ManuellMigreringRequest; feilmelding?: never }
  | { request?: never; feilmelding: string };

/**
 * Gjør skjemaet om til en request. Tomme felt sendes som `null`. Backend kontrollerer at feltene følger
 * rekkefølgen i behandlingen.
 */
export function lagManuellMigreringRequest(
  skjema: ManuellMigreringSkjema
): ManuellMigreringRequestResultat {
  const personident = skjema.personident.replace(/\s/g, "");
  if (personident === "") {
    return { feilmelding: "Fyll ut fødselsnummer." };
  }

  const trygdetid = skjema.trygdetidIÅr.trim();
  if (trygdetid !== "" && !/^\d+$/.test(trygdetid)) {
    return { feilmelding: "Trygdetid må være et helt antall år." };
  }

  const diagnosekode = skjema.diagnosekode.trim();
  return {
    request: {
      personident,
      diagnosekode: diagnosekode === "" ? null : diagnosekode,
      sats: skjema.sats === "" ? null : skjema.sats,
      trygdetidIÅr: trygdetid === "" ? null : Number(trygdetid),
      hjemmelbokstav: skjema.hjemmelbokstav === "" ? null : skjema.hjemmelbokstav,
    },
  };
}
