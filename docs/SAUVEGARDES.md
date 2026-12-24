# Sauvegardes de la base Keneyaso

Une sauvegarde n'existe vraiment que si elle se restaure. Les scripts ci-dessous font trois choses : une sauvegarde
vérifiée chaque jour, une copie hors du serveur, et un essai de restauration à faire chaque mois.

## Sur un poste Windows (PostgreSQL installé)

Scripts dans `scripts/sauvegarde/` :

| Script | Rôle |
|---|---|
| `sauvegarde-postgresql.ps1` | Sauvegarde datée `keneyaso-AAAA-MM-JJ_HHmm.dump`, relue pour vérification, copie vers un second disque, suppression après 30 jours, journal `sauvegarde.log`. |
| (même script) | Archive datée `fichiers-….zip` des logos, cachets, photos et justificatifs du dossier `images_du_projet`. |
| `installer-sauvegarde-quotidienne.ps1` | Programme la sauvegarde chaque jour (tâche planifiée Windows). À lancer une fois, en administrateur. |
| `essai-restauration.ps1` | Recharge la dernière sauvegarde dans une base temporaire, compte les données, puis supprime cette base. La vraie base n'est jamais touchée. |

### 1. Donner le mot de passe à PostgreSQL, sans l'écrire dans un script

Créez le fichier `%APPDATA%\postgresql\pgpass.conf` du compte Windows qui lancera la sauvegarde, avec une ligne :

```
localhost:5432:*:keneyaso:LE_MOT_DE_PASSE_DE_LA_BASE
```

Pour l'essai de restauration, le compte `keneyaso` doit pouvoir créer une base : dans `psql` connecté en `postgres`,
`ALTER ROLE keneyaso CREATEDB;`.

### 2. Faire une première sauvegarde à la main

```powershell
.\scripts\sauvegarde\sauvegarde-postgresql.ps1 -Dossier D:\Sauvegardes\Keneyaso -CopieVers E:\Keneyaso
```

`-CopieVers` est un second emplacement : disque USB, NAS, ou dossier synchronisé (OneDrive, Google Drive). Une
sauvegarde restée sur le même disque que la base disparaît avec lui (panne, vol, rançongiciel).

### 3. Programmer la sauvegarde quotidienne

Dans PowerShell ouvert **en administrateur** :

```powershell
.\scripts\sauvegarde\installer-sauvegarde-quotidienne.ps1 -Heure 02:00 -Dossier D:\Sauvegardes\Keneyaso -CopieVers E:\Keneyaso
```

Si le poste est éteint à 02:00, la sauvegarde part à son prochain démarrage. Vérifiez de temps en temps la fin du
fichier `sauvegarde.log` : chaque jour doit finir par « Sauvegarde terminée avec succès ».

### 4. Chaque mois : prouver que la sauvegarde se restaure

```powershell
.\scripts\sauvegarde\essai-restauration.ps1 -Dossier D:\Sauvegardes\Keneyaso
```

Résultat attendu : `RÉUSSI : … tables, … patient(s), schéma en version …`.

## Sur un serveur avec Docker

`docker-compose.yml` contient un service `sauvegarde` : chaque nuit à 02:00 (heure de Bamako), une sauvegarde
vérifiée de la base (`keneyaso-….dump`) et une archive des logos, cachets, photos et justificatifs
(`fichiers-….tar.gz`) sont écrites dans `./sauvegardes`, gardées 30 jours. Copiez ce dossier hors du serveur (rsync, rclone…).
Si le serveur était éteint à 02:00, la sauvegarde se fait dix minutes après son démarrage.

Une sauvegarde tout de suite, sans attendre la nuit :

```
docker compose exec sauvegarde sh /sauvegarde-docker.sh maintenant
```

Restaurer (à lancer dans `backend`). La situation actuelle est d'abord sauvegardée, la sauvegarde est remise dans une base
à part, et la base en place n'est remplacée que si tout a réussi :

```
bash scripts/sauvegarde/restaurer-docker.sh sauvegardes/keneyaso-….dump sauvegardes/fichiers-….tar.gz
```

Les données saisies depuis cette sauvegarde ne seront plus dans l'application : prévenez l'équipe.

## Restaurer pour de vrai, sans Docker (après une panne)

Application arrêtée, sur la base vide ou à remplacer :

```
pg_restore --host=localhost --username=keneyaso --dbname=keneyaso --clean --if-exists --no-owner keneyaso-AAAA-MM-JJ_HHmm.dump
```

Remettez ensuite les logos, cachets, photos et justificatifs : décompressez la dernière archive `fichiers-…` dans
`images_du_projet`.

Puis redémarrez l'application : Flyway voit la version du schéma enregistrée dans la sauvegarde et applique seulement
les scripts plus récents.
