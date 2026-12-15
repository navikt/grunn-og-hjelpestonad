CREATE TABLE konsistensavstemming (
    transaksjon_id UUID PRIMARY KEY,
    status TEXT NOT NULL DEFAULT 'OPPRETTET' CHECK (status IN ('OPPRETTET', 'STARTET', 'FULLFØRT')),
    antall_batcher INT NOT NULL CHECK (antall_batcher >= 0),
    opprettet_tid TIMESTAMP NOT NULL DEFAULT LOCALTIMESTAMP,
    endret_tid TIMESTAMP NOT NULL DEFAULT LOCALTIMESTAMP
);

CREATE TABLE konsistensavstemming_batch (
    transaksjon_id UUID NOT NULL REFERENCES konsistensavstemming (transaksjon_id),
    batchnummer INT NOT NULL CHECK (batchnummer > 0),
    status TEXT NOT NULL DEFAULT 'OPPRETTET' CHECK (status IN ('OPPRETTET', 'KLARGJORT', 'FULLFØRT')),
    opprettet_tid TIMESTAMP NOT NULL DEFAULT LOCALTIMESTAMP,
    endret_tid TIMESTAMP NOT NULL DEFAULT LOCALTIMESTAMP,
    PRIMARY KEY (transaksjon_id, batchnummer)
);
