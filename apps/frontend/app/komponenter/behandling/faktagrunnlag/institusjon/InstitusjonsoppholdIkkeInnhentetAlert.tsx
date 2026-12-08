import type React from "react";
import { BodyShort, LocalAlert, VStack } from "@navikt/ds-react";
import { HentPåNyttFraInst2Knapp } from "./HentPåNyttFraInst2Knapp";

export const InstitusjonsoppholdIkkeInnhentetAlert: React.FC<{
  innhentInstitusjonsoppholdFraInst2: () => void;
  laster: boolean;
}> = ({ innhentInstitusjonsoppholdFraInst2, laster }) => {
  return (
    <LocalAlert status="error">
      <LocalAlert.Content>
        <VStack gap="space-8" align="start">
          <BodyShort>
            Institusjonsopphold er ikke hentet fra INST2. Du må vurdere vilkåret manuelt.
          </BodyShort>
          <HentPåNyttFraInst2Knapp
            size="small"
            variant="secondary"
            innhentInstitusjonsoppholdFraInst2={innhentInstitusjonsoppholdFraInst2}
            laster={laster}
          />
        </VStack>
      </LocalAlert.Content>
    </LocalAlert>
  );
};
