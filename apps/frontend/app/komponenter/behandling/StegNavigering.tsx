import React from "react";
import { Button, HStack } from "@navikt/ds-react";
import { Link } from "react-router";
import { useBehandlingContext } from "~/fellesContext/BehandlingContext";
import { useErLesevisning } from "~/hooks/useErLesevisning";
import { useStegNavigering } from "~/hooks/useStegNavigering";
import { utledNesteStegModus } from "~/komponenter/behandling/stegNavigeringRegel";
import type { StegPath } from "~/komponenter/navbar/BehandlingFaner";

interface StegNavigeringProps {
  stegPath: StegPath;
  nesteDisabled?: boolean;
  nesteLaster?: boolean;
  onNeste?: () => void;
}

export const StegNavigering: React.FC<StegNavigeringProps> = ({
  stegPath,
  nesteDisabled,
  nesteLaster,
  onNeste,
}) => {
  const { behandling } = useBehandlingContext();
  const erLesevisning = useErLesevisning();
  const { nesteSteg, forrigeSteg, navigerTilNeste, harForrigeSteg } = useStegNavigering(stegPath);

  const nesteStegModus = utledNesteStegModus({
    nesteSteg,
    erLesevisning,
    behandling,
    harEgenHandling: onNeste !== undefined,
    erDeaktivert: !!nesteDisabled,
    erLastende: !!nesteLaster,
  });
  const visNeste = nesteStegModus.type !== "skjult";

  const justify = harForrigeSteg && visNeste ? "space-between" : visNeste ? "end" : "start";

  return (
    <HStack justify={justify}>
      {forrigeSteg && (
        <Button as={Link} to={`../${forrigeSteg.path}`} relative="path" variant="secondary">
          Tilbake
        </Button>
      )}
      {nesteStegModus.type === "lenke" && (
        <Button as={Link} to={nesteStegModus.sti} relative="path">
          Neste
        </Button>
      )}
      {nesteStegModus.type === "knapp" && (
        <Button onClick={onNeste ?? navigerTilNeste} disabled={nesteDisabled} loading={nesteLaster}>
          Neste
        </Button>
      )}
    </HStack>
  );
};
