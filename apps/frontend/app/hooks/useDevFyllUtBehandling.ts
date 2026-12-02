import { useState } from "react";
import { fyllUtBehandling } from "~/api/generated/sdk.gen";
import { feilmeldingFra } from "~/komponenter/behandling/vilkår/felles/feilmeldingFra";

interface DevFyllUtBehandlingState {
  laster: boolean;
  feilmelding: string | null;
  erFyltUt: boolean;
}

export const useDevFyllUtBehandling = () => {
  const [state, settState] = useState<DevFyllUtBehandlingState>({
    laster: false,
    feilmelding: null,
    erFyltUt: false,
  });

  const kjørFyllUtBehandling = async (behandlingId: string): Promise<boolean> => {
    settState({ laster: true, feilmelding: null, erFyltUt: false });

    try {
      await fyllUtBehandling({
        path: { behandlingId },
        throwOnError: true,
      });
    } catch (feil: unknown) {
      settState({
        laster: false,
        feilmelding: feilmeldingFra(feil, "Kunne ikke fylle ut behandlingen."),
        erFyltUt: false,
      });
      return false;
    }

    settState({ laster: false, feilmelding: null, erFyltUt: true });
    return true;
  };

  return {
    kjørFyllUtBehandling,
    laster: state.laster,
    feilmelding: state.feilmelding,
    erFyltUt: state.erFyltUt,
  };
};
