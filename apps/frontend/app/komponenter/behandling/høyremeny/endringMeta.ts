import type React from "react";
import {
  PlusCircleIcon,
  PaperplaneIcon,
  TasklistIcon,
  CheckmarkCircleIcon,
  NotePencilIcon,
  TrashIcon,
  XMarkOctagonIcon,
} from "@navikt/aksel-icons";
import type { EndringType, BehandlingEndring } from "~/types/endringshistorikk";
import type { TagFarge } from "~/types/farge";

export interface EndringMeta {
  tekst: string;
  ikon: React.ElementType;
  farge: TagFarge;
  erMilepæl: boolean;
}

export const endringMeta: Record<EndringType, EndringMeta> = {
  BEHANDLING_OPPRETTET: {
    tekst: "Behandling opprettet",
    ikon: PlusCircleIcon,
    farge: "success",
    erMilepæl: true,
  },
  SENDT_TIL_BESLUTTER: {
    tekst: "Sendt til beslutter",
    ikon: PaperplaneIcon,
    farge: "info",
    erMilepæl: true,
  },
  VILKÅR_VURDERING_OPPRETTET: {
    tekst: "Vilkår opprettet",
    ikon: TasklistIcon,
    farge: "info",
    erMilepæl: false,
  },
  VILKÅR_VURDERING_OPPDATERT: {
    tekst: "Vilkår oppdatert",
    ikon: TasklistIcon,
    farge: "info",
    erMilepæl: false,
  },
  VILKÅR_VURDERING_SLETTET: {
    tekst: "Vilkår slettet",
    ikon: TrashIcon,
    farge: "warning",
    erMilepæl: false,
  },
  VILKÅR_VURDERING_FULLFØRT: {
    tekst: "Vilkårsvurdering fullført",
    ikon: CheckmarkCircleIcon,
    farge: "success",
    erMilepæl: true,
  },
  INNGANGSVILKÅR_VURDERING_FULLFØRT: {
    tekst: "Vurdering av inngangsvilkår fullført",
    ikon: CheckmarkCircleIcon,
    farge: "success",
    erMilepæl: true,
  },
  SATS_OG_TRYGDETID_FULLFØRT: {
    tekst: "Sats og trygdetid fullført",
    ikon: CheckmarkCircleIcon,
    farge: "success",
    erMilepæl: true,
  },
  VEDTAK_LAGRET: {
    tekst: "Vedtak lagret",
    ikon: CheckmarkCircleIcon,
    farge: "success",
    erMilepæl: false,
  },
  ÅRSAK_LAGRET: {
    tekst: "Årsak lagret",
    ikon: NotePencilIcon,
    farge: "info",
    erMilepæl: false,
  },
  ÅRSAK_OPPDATERT: {
    tekst: "Årsak oppdatert",
    ikon: NotePencilIcon,
    farge: "info",
    erMilepæl: false,
  },
  BESLUTTER_GODKJENT: {
    tekst: "Beslutter godkjent",
    ikon: CheckmarkCircleIcon,
    farge: "success",
    erMilepæl: true,
  },
  BESLUTTER_UNDERKJENT: {
    tekst: "Beslutter underkjent",
    ikon: XMarkOctagonIcon,
    farge: "warning",
    erMilepæl: true,
  },
  BEHANDLING_HENLAGT: {
    tekst: "Behandling henlagt",
    ikon: XMarkOctagonIcon,
    farge: "danger",
    erMilepæl: true,
  },
  TRYGDETID_OPPRETTET: {
    tekst: "Trygdetid opprettet",
    ikon: TasklistIcon,
    farge: "info",
    erMilepæl: false,
  },
  TRYGDETID_OPPDATERT: {
    tekst: "Trygdetid oppdatert",
    ikon: TasklistIcon,
    farge: "info",
    erMilepæl: false,
  },
  TRYGDETID_SLETTET: {
    tekst: "Trygdetid slettet",
    ikon: TrashIcon,
    farge: "warning",
    erMilepæl: false,
  },
  MIGRERT: {
    tekst: "Migrert og sendt til iverksetting",
    ikon: CheckmarkCircleIcon,
    farge: "success",
    erMilepæl: true,
  },
};

export interface EndringGruppe {
  utførtAv: string;
  endringer: BehandlingEndring[];
}

export const grupperKonsekutiveEndringer = (endringer: BehandlingEndring[]): EndringGruppe[] => {
  const grupper: EndringGruppe[] = [];

  for (const endring of endringer) {
    const sisteGruppe = grupper[grupper.length - 1];

    if (sisteGruppe && sisteGruppe.utførtAv === endring.utførtAv) {
      sisteGruppe.endringer.push(endring);
    } else {
      grupper.push({ utførtAv: endring.utførtAv, endringer: [endring] });
    }
  }

  return grupper;
};
