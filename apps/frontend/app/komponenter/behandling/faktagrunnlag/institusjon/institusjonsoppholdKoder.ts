const institusjonstypeTekst: Record<string, string> = {
  AS: "Alders- og sykehjem",
  FO: "Fengsel",
  HS: "Helseinstitusjon",
  BV: "Barnevernsinstitusjon",
  Ukjent: "Ukjent institusjonstype",
};

const kategoriTekst: Record<string, string> = {
  A: "Alders- og sykehjem",
  D: "Dagpasient",
  F: "Ferieopphold",
  H: "Heldøgnpasient",
  P: "Fødsel",
  R: "Opptreningsinstitusjon",
  S: "Soningsfange",
  V: "Varetektsfange",
};

const varighetTekst: Record<string, string> = {
  K: "Kortvarig",
  L: "Langvarig",
  U: "Ubestemt",
};

const kildeTekst: Record<string, string> = {
  APPBRK: "Saksbehandler i INST2",
  KDI: "Kriminalomsorgen",
  INNRAPPORTERING: "Institusjonen",
};

function tekstForKode(tekster: Record<string, string>, kode: string | null | undefined) {
  if (!kode) return undefined;
  return Object.hasOwn(tekster, kode) ? tekster[kode] : kode;
}

export const institusjonstypeTekstForKode = (kode: string | null | undefined) =>
  tekstForKode(institusjonstypeTekst, kode);
export const kategoriTekstForKode = (kode: string | null | undefined) =>
  tekstForKode(kategoriTekst, kode);
export const varighetTekstForKode = (kode: string | null | undefined) =>
  tekstForKode(varighetTekst, kode);
export const kildeTekstForKode = (kode: string | null | undefined) =>
  tekstForKode(kildeTekst, kode);
