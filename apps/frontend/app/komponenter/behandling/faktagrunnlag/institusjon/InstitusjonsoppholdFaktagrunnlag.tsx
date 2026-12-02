import type React from "react";
import { BodyShort, Heading, HStack, LocalAlert, Table, VStack } from "@navikt/ds-react";
import type { InstitusjonsoppholdResponse } from "~/api/generated/types.gen";
import { formaterIsoDatoTid } from "~/utils/utils";
import { feilmeldingFra } from "../../vilkår/felles/feilmeldingFra";
import { visDato } from "../../vilkår/felles/useVilkårSkjema";
import { HentPåNyttFraInst2Knapp } from "./HentPåNyttFraInst2Knapp";
import { InstitusjonsoppholdIkkeInnhentetAlert } from "./InstitusjonsoppholdIkkeInnhentetAlert";
import { InstitusjonsoppholdLesefeilAlert } from "./InstitusjonsoppholdLesefeilAlert";
import {
  institusjonstypeTekstForKode,
  kategoriTekstForKode,
  varighetTekstForKode,
} from "./institusjonsoppholdKoder";
import { OppholdDetaljer } from "./OppholdDetaljer";
import type { InstitusjonsoppholdFaktagrunnlagTilstand } from "./useInstitusjonsoppholdFaktagrunnlag";

/** Om grunnlagskolonnen skal vises. Under lasting og uten opphold vises ingenting. */
export function harInstitusjonsoppholdGrunnlag(
  tilstand: InstitusjonsoppholdFaktagrunnlagTilstand
): boolean {
  if (tilstand.error !== undefined) return true;
  const grunnlag = tilstand.institusjonsoppholdFaktagrunnlag;
  if (!grunnlag) return false;
  return !grunnlag.hentetTidspunkt || grunnlag.institusjonsopphold.length > 0;
}

export const InstitusjonsoppholdFaktagrunnlag: React.FC<{
  tilstand: InstitusjonsoppholdFaktagrunnlagTilstand;
}> = ({ tilstand }) => {
  const {
    institusjonsoppholdFaktagrunnlag,
    error,
    lesLagretFaktagrunnlagPåNytt,
    innhentInstitusjonsoppholdFraInst2,
    laster,
    innhentingsfeil,
  } = tilstand;

  const hentetTidspunkt = institusjonsoppholdFaktagrunnlag?.hentetTidspunkt;
  const institusjonsopphold = institusjonsoppholdFaktagrunnlag?.institusjonsopphold ?? [];

  return (
    <VStack gap="space-12">
      {error !== undefined && (
        <InstitusjonsoppholdLesefeilAlert
          lesLagretFaktagrunnlagPåNytt={lesLagretFaktagrunnlagPåNytt}
        />
      )}

      {error === undefined && institusjonsoppholdFaktagrunnlag && !hentetTidspunkt && (
        <InstitusjonsoppholdIkkeInnhentetAlert
          innhentInstitusjonsoppholdFraInst2={innhentInstitusjonsoppholdFraInst2}
          laster={laster}
        />
      )}

      {error === undefined && hentetTidspunkt && institusjonsopphold.length > 0 && (
        <>
          <Heading level="3" size="xsmall">
            Institusjonsopphold
          </Heading>
          <HStack gap="space-8" align="center" justify="space-between">
            <BodyShort size="small" textColor="subtle">
              Hentet fra INST2 {formaterIsoDatoTid(hentetTidspunkt)}
            </BodyShort>
            <HentPåNyttFraInst2Knapp
              size="xsmall"
              variant="tertiary"
              innhentInstitusjonsoppholdFraInst2={innhentInstitusjonsoppholdFraInst2}
              laster={laster}
            />
          </HStack>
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
        </>
      )}

      <div aria-live="polite" aria-atomic="true">
        {innhentingsfeil && (
          <LocalAlert status="error">
            <LocalAlert.Content>
              {feilmeldingFra(
                innhentingsfeil.feil,
                "Kunne ikke hente institusjonsopphold fra INST2."
              )}
            </LocalAlert.Content>
          </LocalAlert>
        )}
      </div>
    </VStack>
  );
};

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
