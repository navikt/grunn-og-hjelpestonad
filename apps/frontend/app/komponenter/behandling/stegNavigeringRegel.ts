import type { BehandlingSteg } from "../navbar/BehandlingFaner";
import { erFaneLåst, type BehandlingForFaner } from "../navbar/behandlingFaneRegel.ts";

export type NesteStegModus =
  { type: "skjult" } | { type: "lenke"; sti: string } | { type: "knapp" };

export interface UtledNesteStegModusParametre {
  nesteSteg: Pick<BehandlingSteg, "path" | "behandlingssteg"> | null;
  erLesevisning: boolean;
  behandling: BehandlingForFaner | undefined;
  harEgenHandling: boolean;
  erDeaktivert: boolean;
  erLastende: boolean;
}

// Lesevisning og beslutter navigerer bare med lenke, aldri med en handling som muterer data.
// Neste vises ikke når neste fane er låst.
export function utledNesteStegModus(parametre: UtledNesteStegModusParametre): NesteStegModus {
  if (!parametre.nesteSteg) {
    return { type: "skjult" };
  }

  const nesteStegSomLenke: NesteStegModus = {
    type: "lenke",
    sti: `../${parametre.nesteSteg.path}`,
  };

  if (parametre.erLesevisning) {
    const erNesteStegLåst = erFaneLåst(parametre.nesteSteg.behandlingssteg, parametre.behandling);
    return erNesteStegLåst ? { type: "skjult" } : nesteStegSomLenke;
  }

  const skalViseNesteSomKnapp =
    parametre.harEgenHandling || parametre.erDeaktivert || parametre.erLastende;
  return skalViseNesteSomKnapp ? { type: "knapp" } : nesteStegSomLenke;
}
