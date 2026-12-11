import { useParams } from "react-router";
import { Loader, LocalAlert, VStack } from "@navikt/ds-react";
import React from "react";
import { useHentDokumenter } from "~/hooks/useHentDokumenter";
import { Dokumentliste } from "~/komponenter/dokumentoversikt/Dokumentliste";

export default function Dokumentoversikt() {
  const { fagsakPersonId } = useParams<{ fagsakPersonId: string }>();
  const { dokumenter, laster, melding } = useHentDokumenter(fagsakPersonId);

  if (laster) {
    return (
      <div>
        Henter dokumenter...
        <Loader title="Laster..." />
      </div>
    );
  }

  if (!dokumenter || !fagsakPersonId) {
    return (
      <VStack gap="space-4" style={{ padding: "2rem" }}>
        <LocalAlert status="error">
          <LocalAlert.Header>
            <LocalAlert.Title>Kunne ikke hente dokumenter</LocalAlert.Title>
          </LocalAlert.Header>
          <LocalAlert.Content>
            {melding ?? "Vi kunne ikke hente dokumenter. Prøv igjen senere."}
          </LocalAlert.Content>
        </LocalAlert>
      </VStack>
    );
  }
  return (
    <VStack>
      <Dokumentliste dokumenter={dokumenter} medScroll fagsakPersonId={fagsakPersonId} />
    </VStack>
  );
}
