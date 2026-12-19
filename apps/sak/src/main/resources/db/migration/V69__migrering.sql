CREATE TABLE migrering
(
    id             UUID PRIMARY KEY,
    personident    TEXT NOT NULL,
    status         TEXT NOT NULL CHECK (status IN ('AVVIST', 'STARTET')),
    blokkeringer   JSONB NOT NULL,
    opprettet_av   TEXT NOT NULL,
    opprettet_tid  TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX unik_startet_migrering_per_person
    ON migrering (personident) WHERE status = 'STARTET';
