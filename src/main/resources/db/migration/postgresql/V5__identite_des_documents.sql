-- Identité légale et bancaire de la structure, imprimée sur les reçus, factures et bordereaux.
ALTER TABLE structure ADD COLUMN IF NOT EXISTS nif varchar(60);
ALTER TABLE structure ADD COLUMN IF NOT EXISTS rccm varchar(80);
ALTER TABLE structure ADD COLUMN IF NOT EXISTS compte_bancaire varchar(255);
ALTER TABLE structure ADD COLUMN IF NOT EXISTS responsable varchar(160);
