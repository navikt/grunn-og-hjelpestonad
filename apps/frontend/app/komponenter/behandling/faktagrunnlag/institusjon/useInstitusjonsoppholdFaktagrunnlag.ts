import { useCallback, useState } from "react";
import {
  hentInstitusjonsoppholdFaktagrunnlag,
  innhentFaktagrunnlagFraInst2,
} from "~/api/generated/sdk.gen";
import { useApiKall } from "../../vilkår/felles/useApiKall";
import { useHentetFaktagrunnlag } from "../usePdlFaktagrunnlag";

type InnhentOptions = Parameters<typeof innhentFaktagrunnlagFraInst2>[0];

type SisteInnhentingsfeil = { behandlingId: string; feil: unknown };

const hentInstitusjonsoppholdFraBackend = (behandlingId: string, signal: AbortSignal) =>
  hentInstitusjonsoppholdFaktagrunnlag({
    path: { behandlingId },
    signal,
    throwOnError: true,
  }).then(({ data }) => {
    if (data === undefined) {
      throw new Error("Tomt svar ved henting av institusjonsopphold");
    }
    return data;
  });

export function useInstitusjonsoppholdFaktagrunnlag(behandlingId: string) {
  const [hentIndeks, settHentIndeks] = useState(0);
  const lesLagretFaktagrunnlagPåNytt = useCallback(
    () => settHentIndeks((indeks) => indeks + 1),
    []
  );

  const hentet = useHentetFaktagrunnlag(
    behandlingId,
    hentIndeks,
    hentInstitusjonsoppholdFraBackend
  );

  const innhentFraInst2Kall = useCallback(
    (options: InnhentOptions) => innhentFaktagrunnlagFraInst2({ ...options, throwOnError: true }),
    []
  );
  const innhentFraInst2 = useApiKall(innhentFraInst2Kall);
  const [sisteInnhentingsfeil, settSisteInnhentingsfeil] = useState<SisteInnhentingsfeil>();

  const innhentInstitusjonsoppholdFraInst2 = () => {
    settSisteInnhentingsfeil(undefined);
    innhentFraInst2.kall(
      { path: { behandlingId } },
      {
        onSuccess: lesLagretFaktagrunnlagPåNytt,
        onError: (feil) => settSisteInnhentingsfeil({ behandlingId, feil }),
      }
    );
  };

  // Feil fra en annen behandling skal ikke vises her, samme som for GET.
  const innhentingsfeil =
    sisteInnhentingsfeil?.behandlingId === behandlingId ? sisteInnhentingsfeil : undefined;

  return {
    institusjonsoppholdFaktagrunnlag: hentet.respons,
    error: hentet.error,
    lasterLagretFaktagrunnlag: hentet.laster,
    lesLagretFaktagrunnlagPåNytt,
    innhentInstitusjonsoppholdFraInst2,
    laster: innhentFraInst2.laster,
    innhentingsfeil,
  };
}

export type InstitusjonsoppholdFaktagrunnlagTilstand = ReturnType<
  typeof useInstitusjonsoppholdFaktagrunnlag
>;
