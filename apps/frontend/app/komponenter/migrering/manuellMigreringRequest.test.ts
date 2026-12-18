import { describe, it } from "node:test";
import assert from "node:assert/strict";
import {
  lagManuellMigreringRequest,
  type ManuellMigreringSkjema,
} from "./manuellMigreringRequest.ts";

const tomtSkjema: ManuellMigreringSkjema = {
  personident: "",
  diagnosekode: "",
  sats: "",
  trygdetidIÅr: "",
  hjemmelbokstav: "",
};

describe("lagManuellMigreringRequest", () => {
  it("krever fødselsnummer", () => {
    assert.deepEqual(lagManuellMigreringRequest(tomtSkjema), {
      feilmelding: "Fyll ut fødselsnummer.",
    });
  });

  it("sender tomme felt som null og fjerner mellomrom i fødselsnummeret", () => {
    assert.deepEqual(lagManuellMigreringRequest({ ...tomtSkjema, personident: "123456 78901" }), {
      request: {
        personident: "12345678901",
        diagnosekode: null,
        sats: null,
        trygdetidIÅr: null,
        hjemmelbokstav: null,
      },
    });
  });

  it("sender fullt grunnlag", () => {
    assert.deepEqual(
      lagManuellMigreringRequest({
        personident: "12345678901",
        diagnosekode: " K900 ",
        sats: "SATS_1",
        trygdetidIÅr: "40",
        hjemmelbokstav: "F",
      }),
      {
        request: {
          personident: "12345678901",
          diagnosekode: "K900",
          sats: "SATS_1",
          trygdetidIÅr: 40,
          hjemmelbokstav: "F",
        },
      }
    );
  });

  it("avviser trygdetid som ikke er et helt antall år", () => {
    assert.deepEqual(
      lagManuellMigreringRequest({
        ...tomtSkjema,
        personident: "12345678901",
        trygdetidIÅr: "12,5",
      }),
      { feilmelding: "Trygdetid må være et helt antall år." }
    );
  });
});
