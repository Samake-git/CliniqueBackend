-- MySQL. Apply once to a backed-up database before starting the updated application.
-- Existing accounts are assigned to the historical Keneyaso establishment.
-- This migration introduces structure settings only; business data isolation is pending.
CREATE TABLE structure (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    version BIGINT NOT NULL DEFAULT 0,
    nom VARCHAR(180) NOT NULL,
    adresse VARCHAR(255),
    telephone VARCHAR(255),
    email VARCHAR(255),
    agrement VARCHAR(255),
    devise VARCHAR(3) NOT NULL DEFAULT 'XOF',
    fuseau_horaire VARCHAR(255) NOT NULL DEFAULT 'Africa/Bamako',
    pied_de_page VARCHAR(1000)
);
INSERT INTO structure (nom) VALUES ('Clinique Keneyaso');
ALTER TABLE utilisateur ADD COLUMN structure_id BIGINT NULL;
UPDATE utilisateur SET structure_id = (SELECT id FROM structure WHERE nom = 'Clinique Keneyaso');
ALTER TABLE utilisateur ADD CONSTRAINT fk_utilisateur_structure
    FOREIGN KEY (structure_id) REFERENCES structure(id);
