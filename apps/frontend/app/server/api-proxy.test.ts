import { afterEach, describe, it, mock } from "node:test";
import assert from "node:assert/strict";
import type { Request, Response as ExpressResponse } from "express";
import { lagApiProxy } from "./api-proxy.ts";

function lagRespons() {
  const headere = new Map<string, string>();
  const respons = {
    statusCode: 200,
    setHeader(navn: string, verdi: string) {
      headere.set(navn.toLowerCase(), verdi);
      return respons;
    },
    status(statuskode: number) {
      respons.statusCode = statuskode;
      return respons;
    },
    send() {
      return respons;
    },
    json() {
      return respons;
    },
    end() {
      return respons;
    },
  };
  return { respons: respons as unknown as ExpressResponse, headere };
}

function lagForespørsel(accessToken: string | undefined) {
  return {
    method: "GET",
    url: "/behandling/00000000-0000-0000-0000-000000000000",
    session: { localAuthUser: accessToken ? { accessToken } : undefined },
  } as unknown as Request;
}

describe("lagApiProxy", () => {
  afterEach(() => mock.restoreAll());

  it("ber nettleseren om ikke å lagre svar fra backend", async () => {
    mock.method(globalThis, "fetch", async () =>
      new Response(JSON.stringify({ id: "x" }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      })
    );
    const { respons, headere } = lagRespons();

    await lagApiProxy("http://backend", true)(lagForespørsel("token"), respons);

    assert.equal(headere.get("cache-control"), "no-store");
  });

  it("ber nettleseren om ikke å lagre feilsvar når token mangler", async () => {
    const { respons, headere } = lagRespons();

    await lagApiProxy("http://backend", true)(lagForespørsel(undefined), respons);

    assert.equal(respons.statusCode, 401);
    assert.equal(headere.get("cache-control"), "no-store");
  });
});
