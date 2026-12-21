# Changer la structure de la base (Flyway)

Depuis décembre 2026, l'application ne modifie plus la base toute seule. Le schéma suit des scripts numérotés :

```
src/main/resources/db/migration/postgresql/V1__schema_initial.sql
src/main/resources/db/migration/postgresql/V2__…sql   (les suivants)
```

Au démarrage, Flyway applique les scripts qui manquent, dans l'ordre, une seule fois chacun, et les note dans la table
`flyway_schema_history`. Ensuite Hibernate **vérifie** (`ddl-auto=validate`) que la base correspond au code : s'il
manque une table ou une colonne, l'application refuse de démarrer et dit laquelle. Rien n'est jamais créé, renommé ni
supprimé en silence.

## Quand on ajoute un champ ou une entité

1. Modifier l'entité Java.
2. Écrire le script suivant, par exemple `V2__ajout_telephone_urgence.sql` :

   ```sql
   ALTER TABLE patient ADD COLUMN telephone_urgence varchar(30);
   ```

3. Démarrer l'application : Flyway passe V2, puis Hibernate vérifie.

Règles :
- Ne jamais modifier un script déjà livré (Flyway le refuse : la somme de contrôle change). On corrige par un nouveau script.
- Une nouvelle colonne obligatoire sur une table qui contient déjà des lignes a besoin d'une valeur par défaut
  (`... NOT NULL DEFAULT 0`).
- Pas de contrainte `CHECK` sur les listes de valeurs (énumérations) : elles bloqueraient les valeurs ajoutées plus tard.

## Bases existantes

Une base créée avant Flyway (par l'ancien `ddl-auto=update`) est prise en charge seule au premier démarrage :
Flyway la marque en version 0, puis passe `V1__schema_initial.sql`, écrit pour n'ajouter que ce qui manque. Cela a été
essayé sur une copie de base créée par l'ancienne version, avec ses données : rien n'est perdu.

## En développement

On peut garder l'ancien comportement sur un poste de développement avec
`SPRING_JPA_HIBERNATE_DDL_AUTO=update` dans `.env.properties`, mais tout changement doit quand même avoir son script
`V…` avant d'aller en production, sinon le serveur refusera de démarrer.

## MySQL / MariaDB

Les scripts sont écrits pour PostgreSQL (base par défaut). Sur MySQL, il n'y a pas encore de scripts : y garder
`SPRING_JPA_HIBERNATE_DDL_AUTO=update`, ou passer à PostgreSQL (voir `POSTGRESQL.md`).
