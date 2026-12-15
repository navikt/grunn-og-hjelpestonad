-- Hendelser fra team-rocket.institusjon-opphold-hendelser som har gitt en task, én rad per hendelse og fagsak.
-- Hindrer at samme hendelse gir en ny oppgave når meldingen leses på nytt. Tabellen har ikke fnr.
CREATE TABLE inst2_hendelse
(
    hendelse_id   BIGINT    NOT NULL,
    fagsak_id     UUID      NOT NULL REFERENCES fagsak (id),
    opprettet_tid TIMESTAMP NOT NULL DEFAULT LOCALTIMESTAMP,
    PRIMARY KEY (hendelse_id, fagsak_id)
);
