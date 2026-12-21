# Keneyaso sur PostgreSQL

PostgreSQL est la base par défaut de Keneyaso. Ses tables sont créées et mises à jour par des scripts Flyway
numérotés (voir `MIGRATIONS-BASE.md`) ; Hibernate ne fait que vérifier la base au démarrage. MySQL/MariaDB restent
utilisables en indiquant une URL `jdbc:mysql://…` et `SPRING_JPA_HIBERNATE_DDL_AUTO=update`.

Validé avec PostgreSQL 18.3 : parcours de soins, abonnements, paiements, facturation à la consommation, console
plateforme et contrôle d'accès de toutes les routes, plus deux démarrages successifs sur une base neuve.

## 1. Créer la base et son propriétaire

PostgreSQL 18 est déjà installé sur ce poste (service `postgresql-x64-18`, port 5432). Dans `psql`, connecté avec le
compte `postgres`, choisissez un mot de passe solide :

```sql
CREATE ROLE keneyaso LOGIN PASSWORD 'mot-de-passe-a-choisir';
CREATE DATABASE keneyaso OWNER keneyaso ENCODING 'UTF8';
```

L'application n'a pas besoin du compte `postgres` : le rôle `keneyaso` possède sa base et rien d'autre.

## 2. Pointer l'application vers PostgreSQL

Dans `backend/.env.properties` (fichier local, jamais commité), remplacez les lignes de la base :

```properties
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/keneyaso
SPRING_DATASOURCE_USERNAME=keneyaso
SPRING_DATASOURCE_PASSWORD=mot-de-passe-a-choisir
```

(Ne mettez plus `SPRING_JPA_HIBERNATE_DDL_AUTO=update` : la valeur par défaut `validate` laisse Flyway seul maître du schéma.)

Au premier démarrage, les tables sont créées. Sur une base neuve, il reste à recréer les comptes (inscription des
structures, compte plateforme) comme sur une installation vierge.

## 3. Reprendre les données de MySQL (optionnel)

À faire sur une copie, après une sauvegarde de la base MySQL (`mysqldump`), application arrêtée.

1. Démarrez une fois l'application sur la base PostgreSQL vide (étape 2) pour qu'elle crée les tables, puis arrêtez-la.
2. Copiez les données seules avec [pgloader](https://pgloader.io) (sous Windows, par Docker ou WSL) :

   ```
   LOAD DATABASE
        FROM mysql://root:MOT_DE_PASSE_MYSQL@hote-mysql/clinique
        INTO postgresql://keneyaso:MOT_DE_PASSE_PG@hote-pg/keneyaso
   WITH data only, truncate, disable triggers, reset no sequences
   CAST type tinyint when (= precision 1) to boolean using tinyint-to-boolean,
        type bit when (= precision 1) to boolean using bits-to-boolean;
   ```

3. Recalez les compteurs d'identifiants pour que les prochaines créations ne réutilisent pas un identifiant importé :

   ```
   psql -h localhost -U keneyaso -d keneyaso -v ON_ERROR_STOP=1 -f src/main/resources/db/postgresql/recaler-identifiants.sql
   ```

   (Sous Windows, `set PGCLIENTENCODING=UTF8` avant d'exécuter le script.)

4. Redémarrez l'application et vérifiez quelques écrans : patients, factures, « Mon abonnement ».

Cette reprise n'a pas été répétée sur vos données réelles : faites-la d'abord sur une copie.

## 4. Sauvegardes

Sauvegarde quotidienne vérifiée, copie hors du serveur et essai de restauration : voir `SAUVEGARDES.md`.
À la main :

```
pg_dump -h localhost -U keneyaso -Fc -f keneyaso-AAAA-MM-JJ.dump keneyaso
```

Restauration : `pg_restore -h localhost -U keneyaso -d keneyaso --clean keneyaso-AAAA-MM-JJ.dump`.

## 5. Rejouer la validation

Les tests ordinaires utilisent H2 en mémoire. Pour rejouer les parcours sur un vrai PostgreSQL, créez une base
**jetable** (elle est vidée à chaque test), puis :

```
./mvnw test -Dtest='PostgreSql*Test' -Dkeneyaso.validation.postgres=true \
  -Dkeneyaso.validation.url=jdbc:postgresql://127.0.0.1:5432/keneyaso_validation
```

Mot de passe éventuel dans la variable `KENEYASO_VALIDATION_PASSWORD`. N'utilisez jamais la base de production.

## Point technique

`analyse` est un mot réservé de PostgreSQL. Le réglage `spring.jpa.properties.hibernate.auto_quote_keyword=true` met
automatiquement entre guillemets les noms réservés, quelle que soit la base. Dans du SQL écrit à la main, évitez ces
noms ou mettez-les entre guillemets.
