import type React from "react";
import { Button } from "@navikt/ds-react";
import { ArrowsCirclepathIcon } from "@navikt/aksel-icons";
import { useErLesevisning } from "~/hooks/useErLesevisning";

export const HentPåNyttFraInst2Knapp: React.FC<{
  size: "small" | "xsmall";
  variant: "secondary" | "tertiary";
  innhentInstitusjonsoppholdFraInst2: () => void;
  laster: boolean;
}> = ({ size, variant, innhentInstitusjonsoppholdFraInst2, laster }) => {
  const erLesevisning = useErLesevisning();
  if (erLesevisning) return null;

  return (
    <Button
      type="button"
      size={size}
      variant={variant}
      icon={<ArrowsCirclepathIcon aria-hidden />}
      loading={laster}
      onClick={innhentInstitusjonsoppholdFraInst2}
    >
      Hent på nytt fra INST2
    </Button>
  );
};
