import React from "react";
import { Button, FormSummary, HStack, Heading, Tag, VStack } from "@navikt/ds-react";
import { useBehandlingContext } from "~/fellesContext/BehandlingContext";
import { visPeriode } from "./useVilkårSkjema";

export interface Detalj {
  etikett: string;
  verdi: string;
}

export function begrunnelseDetalj(begrunnelse: string | null | undefined): Detalj[] {
  const tekst = begrunnelse?.trim();
  return tekst ? [{ etikett: "Begrunnelse", verdi: tekst }] : [];
}

export function PeriodeRedigering({
  fraOgMedDato,
  tilOgMedDato,
  children,
}: {
  fraOgMedDato?: string | null;
  tilOgMedDato?: string | null;
  children: React.ReactNode;
}) {
  return (
    <VStack gap="space-16">
      <Heading level="3" size="small">
        Endrer periode: {visPeriode(fraOgMedDato, tilOgMedDato)}
      </Heading>
      {children}
    </VStack>
  );
}

export function PeriodeKort({
  fraOgMedDato,
  tilOgMedDato,
  sistEndretIBehandlingId,
  erVilkårOppfylt,
  detaljer,
  onEndre,
  onSlett,
  sletter = false,
  // Låser Endre og Slett mens et kall pågår.
  opptatt = false,
}: {
  fraOgMedDato?: string | null;
  tilOgMedDato?: string | null;
  sistEndretIBehandlingId: string;
  erVilkårOppfylt?: boolean;
  detaljer: Detalj[];
  onEndre?: () => void;
  onSlett?: () => void;
  sletter?: boolean;
  opptatt?: boolean;
}) {
  const { behandlingId } = useBehandlingContext();
  const erFraTidligereBehandling = sistEndretIBehandlingId !== behandlingId;
  const status =
    erVilkårOppfylt === undefined
      ? undefined
      : erVilkårOppfylt
        ? { tekst: "Oppfylt", farge: "success" as const }
        : { tekst: "Ikke oppfylt", farge: "danger" as const };

  return (
    <FormSummary>
      <FormSummary.Header>
        <HStack gap="space-12" align="center">
          <FormSummary.Heading level="3">
            {visPeriode(fraOgMedDato, tilOgMedDato)}
          </FormSummary.Heading>
          <HStack gap="space-8" align="center">
            {status && (
              <Tag variant="strong" size="small" data-color={status.farge}>
                {status.tekst}
              </Tag>
            )}
            {erFraTidligereBehandling && (
              <Tag variant="moderate" size="small" data-color="neutral">
                Vurdert i tidligere behandling
              </Tag>
            )}
          </HStack>
        </HStack>
      </FormSummary.Header>

      <FormSummary.Answers>
        {detaljer.map((detalj) => (
          <FormSummary.Answer key={detalj.etikett}>
            <FormSummary.Label>{detalj.etikett}</FormSummary.Label>
            <FormSummary.Value>{detalj.verdi}</FormSummary.Value>
          </FormSummary.Answer>
        ))}
      </FormSummary.Answers>

      {(onEndre || onSlett) && (
        <FormSummary.Footer>
          <HStack gap="space-8">
            {onEndre && (
              <Button
                type="button"
                variant="tertiary"
                size="small"
                disabled={opptatt}
                onClick={onEndre}
              >
                Endre
              </Button>
            )}
            {onSlett && (
              <Button
                type="button"
                variant="tertiary"
                size="small"
                loading={sletter}
                disabled={opptatt}
                onClick={onSlett}
              >
                Slett
              </Button>
            )}
          </HStack>
        </FormSummary.Footer>
      )}
    </FormSummary>
  );
}
