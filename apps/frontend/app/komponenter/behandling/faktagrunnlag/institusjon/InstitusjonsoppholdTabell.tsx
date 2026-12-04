import type React from "react";
import { Table } from "@navikt/ds-react";
import type { InstitusjonsoppholdResponse } from "~/api/generated/types.gen";
import { visDato } from "../../vilkår/felles/useVilkårSkjema";
import {
  institusjonstypeTekstForKode,
  kategoriTekstForKode,
  varighetTekstForKode,
} from "./institusjonsoppholdKoder";
import { OppholdDetaljer } from "./OppholdDetaljer";

export const InstitusjonsoppholdTabell: React.FC<{
  institusjonsopphold: InstitusjonsoppholdResponse[];
}> = ({ institusjonsopphold }) => (
  <Table size="small">
    <Table.Header>
      <Table.Row>
        <Table.HeaderCell />
        <Table.HeaderCell scope="col">Periode</Table.HeaderCell>
        <Table.HeaderCell scope="col">Institusjon</Table.HeaderCell>
        <Table.HeaderCell scope="col">Varighet</Table.HeaderCell>
      </Table.Row>
    </Table.Header>
    <Table.Body>
      {institusjonsopphold.map((opphold) => (
        <Table.ExpandableRow
          key={opphold.oppholdId}
          content={<OppholdDetaljer opphold={opphold} />}
        >
          <Table.DataCell>{visOppholdsperiode(opphold)}</Table.DataCell>
          <Table.DataCell>{visInstitusjon(opphold)}</Table.DataCell>
          <Table.DataCell>{varighetTekstForKode(opphold.varighet) ?? "–"}</Table.DataCell>
        </Table.ExpandableRow>
      ))}
    </Table.Body>
  </Table>
);

function visOppholdsperiode(opphold: InstitusjonsoppholdResponse): string {
  const slutt = opphold.faktiskSluttdato ? visDato(opphold.faktiskSluttdato) : "pågår";
  return `${visDato(opphold.startdato)} – ${slutt}`;
}

function visInstitusjon(opphold: InstitusjonsoppholdResponse): string {
  // Type AS og kategori A har samme tekst. Vis den bare én gang.
  const deler = new Set(
    [
      institusjonstypeTekstForKode(opphold.institusjonstype),
      kategoriTekstForKode(opphold.kategori),
    ].filter(Boolean)
  );
  return deler.size > 0 ? [...deler].join(", ") : "–";
}
