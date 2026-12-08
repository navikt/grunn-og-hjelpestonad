import type React from "react";
import { BodyShort, Heading, HStack, LocalAlert, Skeleton, VStack } from "@navikt/ds-react";
import { formaterIsoDatoTid } from "~/utils/utils";
import { feilmeldingFra } from "../../vilkår/felles/feilmeldingFra";
import { HentPåNyttFraInst2Knapp } from "./HentPåNyttFraInst2Knapp";
import { InstitusjonsoppholdIkkeInnhentetAlert } from "./InstitusjonsoppholdIkkeInnhentetAlert";
import { InstitusjonsoppholdLesefeilAlert } from "./InstitusjonsoppholdLesefeilAlert";
import { InstitusjonsoppholdTabell } from "./InstitusjonsoppholdTabell";
import type { InstitusjonsoppholdFaktagrunnlagTilstand } from "./useInstitusjonsoppholdFaktagrunnlag";

/**
 * Grunnlaget står til venstre for vurderingene bare når det finnes opphold å vise i tabellen.
 * Lasting, feil, «ikke hentet» og «ingen opphold» er korte og står over vurderingene, fordi en
 * egen kolonne tar for mye plass. Feilmeldinger er da også vanskeligere å overse.
 */
export function harInstitusjonsoppholdÅVise(
  tilstand: InstitusjonsoppholdFaktagrunnlagTilstand
): boolean {
  return (tilstand.institusjonsoppholdFaktagrunnlag?.institusjonsopphold.length ?? 0) > 0;
}

export const InstitusjonsoppholdFaktagrunnlag: React.FC<{
  tilstand: InstitusjonsoppholdFaktagrunnlagTilstand;
}> = ({ tilstand }) => {
  const {
    institusjonsoppholdFaktagrunnlag,
    error,
    lasterLagretFaktagrunnlag,
    lesLagretFaktagrunnlagPåNytt,
    innhentInstitusjonsoppholdFraInst2,
    laster,
    innhentingsfeil,
  } = tilstand;

  const hentetTidspunkt = institusjonsoppholdFaktagrunnlag?.hentetTidspunkt;
  const institusjonsopphold = institusjonsoppholdFaktagrunnlag?.institusjonsopphold ?? [];

  if (error !== undefined) {
    return (
      <InstitusjonsoppholdLesefeilAlert
        lesLagretFaktagrunnlagPåNytt={lesLagretFaktagrunnlagPåNytt}
      />
    );
  }

  if (lasterLagretFaktagrunnlag) {
    return <Skeleton variant="rectangle" height={80} />;
  }

  return (
    <VStack gap="space-12">
      {institusjonsoppholdFaktagrunnlag && !hentetTidspunkt && (
        <InstitusjonsoppholdIkkeInnhentetAlert
          innhentInstitusjonsoppholdFraInst2={innhentInstitusjonsoppholdFraInst2}
          laster={laster}
        />
      )}

      {hentetTidspunkt && (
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
          {institusjonsopphold.length > 0 ? (
            <InstitusjonsoppholdTabell institusjonsopphold={institusjonsopphold} />
          ) : (
            <BodyShort size="small">Søker har ingen institusjonsopphold i INST2.</BodyShort>
          )}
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
