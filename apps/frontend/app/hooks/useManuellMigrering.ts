import { useCallback, useState } from "react";
import { useNavigate } from "react-router";
import { opprettManuellMigrering } from "~/api/generated/sdk.gen";
import type { ManuellMigreringRequest } from "~/api/generated/types.gen";
import { feilmeldingFra } from "~/komponenter/behandling/vilkår/felles/feilmeldingFra";

export const useManuellMigrering = () => {
  const navigate = useNavigate();
  const [oppretter, settOppretter] = useState(false);
  const [feilmelding, settFeilmelding] = useState<string | null>(null);

  const opprett = useCallback(
    async (request: ManuellMigreringRequest) => {
      settOppretter(true);
      settFeilmelding(null);
      try {
        const { data: manuellMigrering } = await opprettManuellMigrering({
          body: request,
          throwOnError: true,
        });
        await navigate(
          `/person/${manuellMigrering.fagsakPersonId}/behandling/${manuellMigrering.behandlingId}/arsak-behandling`
        );
      } catch (feil) {
        settFeilmelding(feilmeldingFra(feil, "Kunne ikke opprette migreringsbehandlingen."));
      } finally {
        settOppretter(false);
      }
    },
    [navigate]
  );

  return { opprett, oppretter, feilmelding, settFeilmelding };
};
