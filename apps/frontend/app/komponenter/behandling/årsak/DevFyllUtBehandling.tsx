import React from "react";
import { Alert, BodyShort, Box, Button, VStack } from "@navikt/ds-react";
import { useNavigate, useRouteLoaderData } from "react-router";
import { useBehandlingContext } from "~/fellesContext/BehandlingContext";
import { useDevFyllUtBehandling } from "~/hooks/useDevFyllUtBehandling";
import { oppdaterEndringshistorikk } from "~/utils/endringshistorikkEvent";

export const DevFyllUtBehandling: React.FC = () => {
  const navigate = useNavigate();
  const { env } =
    useRouteLoaderData<{
      env: "lokalt" | "development" | "production";
    }>("root") || {};

  const { behandlingId, hentBehandlingPåNytt, hentÅrsakData } = useBehandlingContext();
  const { kjørFyllUtBehandling, laster, feilmelding } = useDevFyllUtBehandling();

  const erDevEllerLokalt = env === "lokalt" || env === "development";

  if (!erDevEllerLokalt || !behandlingId) {
    return null;
  }

  const handleFyllUtBehandling = async () => {
    const harFyltUtBehandling = await kjørFyllUtBehandling(behandlingId);
    if (harFyltUtBehandling) {
      oppdaterEndringshistorikk();
      await Promise.all([hentBehandlingPåNytt(), hentÅrsakData()]);
      navigate("../brev", { relative: "path" });
    }
  };

  return (
    <Box borderColor="neutral" borderWidth="1" borderRadius="12" padding="space-16">
      <VStack gap="space-8">
        <BodyShort size="small" weight="semibold">
          KUN DEV - Fyll ut behandling
        </BodyShort>
        <BodyShort size="small">
          Vises bare i dev og lokalt. Fyller ut årsak, medlemskap, diagnose (F900), ekstrautgift
          (bokstav g, sats 1) og trygdetid, og beregner tilkjent ytelse.
        </BodyShort>
        <div>
          <Button
            size="small"
            variant="secondary"
            onClick={handleFyllUtBehandling}
            loading={laster}
          >
            Fyll ut behandlingen
          </Button>
        </div>
        {feilmelding && (
          <Alert size="small" variant="error">
            {feilmelding}
          </Alert>
        )}
      </VStack>
    </Box>
  );
};
