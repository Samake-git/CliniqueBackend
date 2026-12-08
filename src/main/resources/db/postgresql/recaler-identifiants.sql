-- PostgreSQL. À exécuter une fois après avoir importé des données existantes (par exemple depuis MySQL) :
-- chaque compteur d'identifiants repart après le plus grand identifiant déjà présent.
-- Sans risque à relancer.
DO $$
DECLARE
    c record;
    suivant bigint;
BEGIN
    FOR c IN
        SELECT table_schema, table_name, column_name
        FROM information_schema.columns
        WHERE table_schema = current_schema() AND is_identity = 'YES'
    LOOP
        EXECUTE format('SELECT coalesce(max(%I), 0) + 1 FROM %I.%I', c.column_name, c.table_schema, c.table_name)
            INTO suivant;
        EXECUTE format('ALTER TABLE %I.%I ALTER COLUMN %I RESTART WITH %s',
            c.table_schema, c.table_name, c.column_name, suivant);
    END LOOP;
END $$;
