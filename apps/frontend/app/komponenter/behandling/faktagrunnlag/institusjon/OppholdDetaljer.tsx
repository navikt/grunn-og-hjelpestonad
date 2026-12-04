import React from "react";
import { BodyShort } from "@navikt/ds-react";
import type { InstitusjonsoppholdResponse } from "~/api/generated/types.gen";
import { formaterIsoDatoTid } from "~/utils/utils";
import { visDato } from "../../vilkår/felles/useVilkårSkjema";
import { kildeTekstForKode } from "./institusjonsoppholdKoder";
import styles from "./InstitusjonsoppholdFaktagrunnlag.module.css";

export const OppholdDetaljer: React.FC<{ opphold: InstitusjonsoppholdResponse }> = ({
  opphold,
}) => {
  const detaljer = [
    {
      etikett: "Forventet sluttdato",
      verdi: opphold.forventetSluttdato ? visDato(opphold.forventetSluttdato) : undefined,
    },
    {
      etikett: "Forventet tilbake på institusjonen",
      verdi: opphold.forventetGjenopptagelsesdato
        ? visDato(opphold.forventetGjenopptagelsesdato)
        : undefined,
    },
    { etikett: "Tilleggsinformasjon", verdi: opphold.tilleggsinformasjon || undefined },
    { etikett: "Registrert av", verdi: kildeTekstForKode(opphold.kilde) },
    {
      etikett: "Sist endret i INST2",
      verdi: opphold.endringstidspunkt ? formaterIsoDatoTid(opphold.endringstidspunkt) : undefined,
    },
  ].filter((detalj) => detalj.verdi);

  return (
    <dl className={styles.detaljer}>
      {detaljer.map((detalj) => (
        <React.Fragment key={detalj.etikett}>
          <BodyShort as="dt" size="small" weight="semibold">
            {detalj.etikett}
          </BodyShort>
          <BodyShort as="dd" size="small">
            {detalj.verdi}
          </BodyShort>
        </React.Fragment>
      ))}
    </dl>
  );
};
