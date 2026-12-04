ALTER TABLE faktagrunnlag_henting DROP CONSTRAINT faktagrunnlag_henting_kilde;
ALTER TABLE faktagrunnlag_henting ADD CONSTRAINT faktagrunnlag_henting_kilde CHECK (kilde IN ('PDL', 'MEDL', 'INST2'));

CREATE TABLE faktagrunnlag_inst2_institusjonsopphold
(
    id                            UUID      PRIMARY KEY,
    behandling_id                 UUID      NOT NULL REFERENCES behandling (id) ON DELETE CASCADE,
    opphold_id                    BIGINT    NOT NULL,
    institusjonstype              TEXT,
    kategori                      TEXT,
    varighet                      TEXT,
    startdato                     DATE      NOT NULL,
    faktisk_sluttdato             DATE,
    forventet_sluttdato           DATE,
    forventet_gjenopptagelsesdato DATE,
    tilleggsinformasjon           TEXT,
    kilde                         TEXT      NOT NULL,
    endringstidspunkt             TIMESTAMP
);

CREATE INDEX idx_faktagrunnlag_inst2_institusjonsopphold_behandling_id
    ON faktagrunnlag_inst2_institusjonsopphold (behandling_id);
