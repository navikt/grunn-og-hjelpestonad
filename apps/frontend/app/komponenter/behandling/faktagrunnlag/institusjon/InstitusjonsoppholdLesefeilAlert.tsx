import type React from "react";
import { BodyShort, Button, LocalAlert, VStack } from "@navikt/ds-react";

export const InstitusjonsoppholdLesefeilAlert: React.FC<{
  lesLagretFaktagrunnlagPåNytt: () => void;
}> = ({ lesLagretFaktagrunnlagPåNytt }) => {
  return (
    <LocalAlert status="error">
      <LocalAlert.Content>
        <VStack gap="space-8" align="start">
          <BodyShort>Kunne ikke hente institusjonsoppholdene.</BodyShort>
          <Button
            type="button"
            size="small"
            variant="secondary"
            onClick={lesLagretFaktagrunnlagPåNytt}
          >
            Prøv igjen
          </Button>
        </VStack>
      </LocalAlert.Content>
    </LocalAlert>
  );
};
