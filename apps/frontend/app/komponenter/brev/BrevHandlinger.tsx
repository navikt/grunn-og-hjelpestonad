import React from "react";
import { Button, HStack } from "@navikt/ds-react";
import type { Brevmal } from "~/komponenter/brev/typer";
import { useErLesevisning } from "~/hooks/useErLesevisning";
import { useBehandlingContext } from "~/fellesContext/BehandlingContext";

interface Props {
  brevMal: Brevmal | null;
  senderTilBeslutter: boolean;
  handleSendTilBeslutter: () => void;
  erSendtTilBeslutter: boolean;
  harForrigeSteg: boolean;
  navigerTilForrige: () => void;
}

export function BrevHandlinger({
  brevMal,
  senderTilBeslutter,
  handleSendTilBeslutter,
  erSendtTilBeslutter,
  harForrigeSteg,
  navigerTilForrige,
}: Props) {
  const erLesevisning = useErLesevisning();

  const { ansvarligSaksbehandler } = useBehandlingContext();

  const erAnsvarligSaksbehandler = ansvarligSaksbehandler?.rolle === "INNLOGGET_SAKSBEHANDLER";

  return (
    <HStack justify="space-between" flexShrink="0">
      {harForrigeSteg && (
        <Button variant="secondary" onClick={navigerTilForrige}>
          Tilbake
        </Button>
      )}
      {brevMal && (
        <HStack gap="space-24">
          <Button
            onClick={handleSendTilBeslutter}
            disabled={
              senderTilBeslutter ||
              erLesevisning ||
              erSendtTilBeslutter ||
              !erAnsvarligSaksbehandler
            }
          >
            Send til beslutter
          </Button>
        </HStack>
      )}
    </HStack>
  );
}
