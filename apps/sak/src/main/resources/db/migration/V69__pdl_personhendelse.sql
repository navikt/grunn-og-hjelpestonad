-- Personhendelser fra pdl.leesah-v1 som har gitt en task, én rad per hendelse og fagsak.
-- Hindrer at samme hendelse gir en ny oppgave når meldingen leses på nytt. Tabellen har ikke fnr eller opplysninger fra hendelsen.
CREATE TABLE pdl_personhendelse
(
    hendelse_id   TEXT      NOT NULL,
    fagsak_id     UUID      NOT NULL REFERENCES fagsak (id),
    opprettet_tid TIMESTAMP NOT NULL DEFAULT LOCALTIMESTAMP,
    PRIMARY KEY (hendelse_id, fagsak_id)
);
