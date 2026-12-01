-- Behandlingen perioden sist ble lagt inn, endret, forkortet eller delt i.

ALTER TABLE vilkar_medlemskap
    ADD COLUMN sist_endret_i_behandling_id UUID REFERENCES behandling (id);
UPDATE vilkar_medlemskap
SET sist_endret_i_behandling_id = behandling_id;
ALTER TABLE vilkar_medlemskap
    ALTER COLUMN sist_endret_i_behandling_id SET NOT NULL;

ALTER TABLE vilkar_diagnose
    ADD COLUMN sist_endret_i_behandling_id UUID REFERENCES behandling (id);
UPDATE vilkar_diagnose
SET sist_endret_i_behandling_id = behandling_id;
ALTER TABLE vilkar_diagnose
    ALTER COLUMN sist_endret_i_behandling_id SET NOT NULL;

ALTER TABLE vilkar_ekstrautgifter
    ADD COLUMN sist_endret_i_behandling_id UUID REFERENCES behandling (id);
UPDATE vilkar_ekstrautgifter
SET sist_endret_i_behandling_id = behandling_id;
ALTER TABLE vilkar_ekstrautgifter
    ALTER COLUMN sist_endret_i_behandling_id SET NOT NULL;

ALTER TABLE trygdetid
    ADD COLUMN sist_endret_i_behandling_id UUID REFERENCES behandling (id);
UPDATE trygdetid
SET sist_endret_i_behandling_id = behandling_id;
ALTER TABLE trygdetid
    ALTER COLUMN sist_endret_i_behandling_id SET NOT NULL;
