-- Trois textes (réponses gardées pour les renvois, signature de clôture de caisse, rapport mensuel validé) étaient rangés hors de
-- leur table, en « gros objets » PostgreSQL : jamais effacés avec leur ligne, ils faisaient grossir la base et ses sauvegardes sans fin.
-- Ils reviennent dans leur colonne et les anciens sont effacés. Une valeur déjà en clair n'est pas touchée.

CREATE TEMPORARY TABLE ancien_gros_objet ON COMMIT DROP AS
SELECT m.oid AS objet, m.oid::text AS numero
FROM pg_largeobject_metadata m
JOIN pg_roles r ON r.rolname = current_user AND (r.rolsuper OR r.oid = m.lomowner)
WHERE m.oid::text IN (SELECT corps FROM requete_idempotente WHERE corps ~ '^[0-9]{1,10}$'
                      UNION SELECT signature_caissier FROM session_caisse WHERE signature_caissier ~ '^[0-9]{1,10}$'
                      UNION SELECT contenu FROM rapport_mensuel WHERE contenu ~ '^[0-9]{1,10}$');

UPDATE requete_idempotente t SET corps = convert_from(lo_get(a.objet), 'UTF8') FROM ancien_gros_objet a WHERE a.numero = t.corps;
UPDATE session_caisse t SET signature_caissier = convert_from(lo_get(a.objet), 'UTF8') FROM ancien_gros_objet a WHERE a.numero = t.signature_caissier;
UPDATE rapport_mensuel t SET contenu = convert_from(lo_get(a.objet), 'UTF8') FROM ancien_gros_objet a WHERE a.numero = t.contenu;

-- Au plus 3 000 : chaque effacement prend un verrou, et PostgreSQL n'en a qu'un nombre limité.
SELECT count(lo_unlink(objet)) FROM (SELECT objet FROM ancien_gros_objet ORDER BY objet LIMIT 3000) x;
