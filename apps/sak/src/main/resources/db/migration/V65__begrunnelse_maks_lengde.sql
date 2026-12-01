ALTER TABLE vilkar_medlemskap
    ADD CONSTRAINT vilkar_medlemskap_begrunnelse_maks_lengde CHECK (length(begrunnelse) <= 2000);

ALTER TABLE vilkar_diagnose
    ADD CONSTRAINT vilkar_diagnose_begrunnelse_maks_lengde CHECK (length(begrunnelse) <= 2000);

ALTER TABLE vilkar_ekstrautgifter
    ADD CONSTRAINT vilkar_ekstrautgifter_begrunnelse_maks_lengde CHECK (length(begrunnelse) <= 2000);

ALTER TABLE trygdetid
    ADD CONSTRAINT trygdetid_begrunnelse_maks_lengde CHECK (length(begrunnelse) <= 2000);
