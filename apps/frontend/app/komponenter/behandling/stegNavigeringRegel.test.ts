import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { utledNesteStegModus, type UtledNesteStegModusParametre } from "./stegNavigeringRegel.ts";

const vilkarSteg = { path: "vilkar", behandlingssteg: "INNGANGSVILKÅR" } as const;
const satsOgTrygdetidSteg = {
  path: "sats-og-trygdetid",
  behandlingssteg: "SATS_OG_TRYGDETID",
} as const;
const årsakSteg = { path: "arsak-behandling", behandlingssteg: "ÅRSAK" } as const;

const utredesPåInngangsvilkår = { status: "UTREDES", gjeldendeSteg: "INNGANGSVILKÅR" } as const;
const fatterVedtak = { status: "FATTER_VEDTAK", gjeldendeSteg: "VEDTAK_OG_BREV" } as const;
const ferdigstilt = { status: "FERDIGSTILT", gjeldendeSteg: "VEDTAK_OG_BREV" } as const;

function parametre(
  overstyringer: Partial<UtledNesteStegModusParametre>
): UtledNesteStegModusParametre {
  return {
    nesteSteg: vilkarSteg,
    erLesevisning: false,
    behandling: undefined,
    harEgenHandling: false,
    erDeaktivert: false,
    erLastende: false,
    ...overstyringer,
  };
}

describe("utledNesteStegModus", () => {
  it("er skjult når det ikke finnes neste steg", () => {
    assert.deepEqual(utledNesteStegModus(parametre({ nesteSteg: null })), { type: "skjult" });
    assert.deepEqual(utledNesteStegModus(parametre({ nesteSteg: null, erLesevisning: true })), {
      type: "skjult",
    });
  });

  describe("i lesevisning", () => {
    it("gir lenke selv når egen handling, deaktivering og lasting er satt, for ikke-redigerbar behandling", () => {
      for (const behandling of [fatterVedtak, ferdigstilt]) {
        assert.deepEqual(
          utledNesteStegModus(
            parametre({
              erLesevisning: true,
              behandling,
              harEgenHandling: true,
              erDeaktivert: true,
              erLastende: true,
            })
          ),
          { type: "lenke", sti: "../vilkar" }
        );
      }
    });

    it("er skjult når neste steg er etter gjeldendeSteg for redigerbar behandling", () => {
      assert.deepEqual(
        utledNesteStegModus(
          parametre({
            nesteSteg: satsOgTrygdetidSteg,
            erLesevisning: true,
            behandling: utredesPåInngangsvilkår,
          })
        ),
        { type: "skjult" }
      );
    });

    it("gir lenke når neste steg er gjeldendeSteg eller før for redigerbar behandling", () => {
      assert.deepEqual(
        utledNesteStegModus(
          parametre({
            nesteSteg: vilkarSteg,
            erLesevisning: true,
            behandling: utredesPåInngangsvilkår,
          })
        ),
        { type: "lenke", sti: "../vilkar" }
      );
    });

    it("er skjult før behandlingen er lastet, når neste steg ikke er årsak", () => {
      assert.deepEqual(
        utledNesteStegModus(
          parametre({ nesteSteg: vilkarSteg, erLesevisning: true, behandling: undefined })
        ),
        { type: "skjult" }
      );
      assert.deepEqual(
        utledNesteStegModus(
          parametre({ nesteSteg: årsakSteg, erLesevisning: true, behandling: undefined })
        ),
        { type: "lenke", sti: "../arsak-behandling" }
      );
    });
  });

  describe("utenom lesevisning", () => {
    it("gir knapp når egen handling er satt", () => {
      assert.deepEqual(utledNesteStegModus(parametre({ harEgenHandling: true })), {
        type: "knapp",
      });
    });

    it("gir knapp når neste-knappen er deaktivert", () => {
      assert.deepEqual(utledNesteStegModus(parametre({ erDeaktivert: true })), {
        type: "knapp",
      });
    });

    it("gir knapp når neste-knappen laster", () => {
      assert.deepEqual(utledNesteStegModus(parametre({ erLastende: true })), { type: "knapp" });
    });

    it("gir lenke når det ikke finnes egen handling, og knappen verken er deaktivert eller laster", () => {
      assert.deepEqual(utledNesteStegModus(parametre({})), { type: "lenke", sti: "../vilkar" });
    });
  });
});
