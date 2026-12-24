# Mettre Keneyaso en ligne

Ce guide installe l'application sur un serveur Linux loué (VPS), avec une adresse en `https://`, la base de données et
une sauvegarde chaque nuit. Comptez une demi-journée la première fois. Ces étapes ont été essayées le 23/12/2026 sur un
serveur Ubuntu 24.04 local (pannes, restauration et mise à jour comprises). Seuls le vrai nom de domaine, son certificat et
les e-mails restent à vérifier sur le serveur loué : faites-le **avant** d'y mettre de vrais patients.

## 1. Ce qu'il faut avoir

- **Un serveur** Ubuntu ou Debian : 2 processeurs, 4 Go de mémoire et 40 Go de disque pour commencer. À partir d'une trentaine de
  cliniques : 4 processeurs, 8 Go et 80 Go. Mesuré avec 60 cliniques, 509 postes et 243 000 patients : 2 processeurs suffisent en
  journée normale (la moitié des réponses en 0,2 s) mais n'ont plus de marge.
- **Un nom de domaine**, par exemple `app.maclinique.ml`, qui pointe vers l'adresse IP du serveur (enregistrement A).
- **Docker** et son module `docker compose` : `sudo apt-get update && sudo apt-get install -y docker.io docker-compose-v2 docker-buildx`
- Les ports **80 et 443** ouverts, et aucun autre (sauf SSH). La base ne doit jamais être visible d'Internet.

Le `https://` est obligatoire : sans lui, ni les notes vocales ni le travail pendant les coupures ne marchent.

## 2. Construire l'application (sur votre ordinateur)

Dans `backend` :

```
./mvnw package -DskipTests
```

Dans `frontend` :

```
npm ci
npm run build
```

`npm run build` est important : `ng build` seul oublie les fichiers du mode hors connexion.

## 3. Copier sur le serveur

Gardez les deux dossiers côte à côte, par exemple dans `/opt/keneyaso` :

- `backend/` : `docker-compose.yml`, `dockerfile`, `.env.exemple`, `deploiement/`, `scripts/`, `target/Samake-0.0.1-SNAPSHOT.jar`
- `frontend/dist/clinic-management/browser/`

N'envoyez pas `backend/.env.properties` : ce sont les réglages de votre ordinateur.

## 4. Remplir le fichier `.env`

Sur le serveur, dans `backend` :

```
cp .env.exemple .env
chmod 600 .env
nano .env
```

| Réglage | Comment le remplir |
|---|---|
| `KENEYASO_DOMAINE` | `app.maclinique.ml`, sans `https://` |
| `KENEYASO_DB_PASSWORD` | `openssl rand -hex 24` |
| `KENEYASO_JWT_SECRET` | `openssl rand -base64 32` |
| `KENEYASO_ADMIN_EMAIL`, `KENEYASO_ADMIN_PASSWORD` | Premier compte de direction. Un mot de passe long, changé dès la première connexion |
| `KENEYASO_PLATFORM_EMAIL` | Votre adresse pour l'espace Plateforme (gestion des cliniques clientes) |
| `KENEYASO_PLATFORM_PASSWORD_HASH` | `docker run --rm -it caddy:2 caddy hash-password`, puis collez le résultat **entre apostrophes** : `'$2a$14$…'` |
| `KENEYASO_PLATFORM_TOTP_SECRET` | `openssl rand 20 \| base32`, à enregistrer aussi dans l'application d'authentification de votre téléphone |
| `KENEYASO_EMETTEUR_NOM`, `…_ADRESSE`, `…_TELEPHONE`, `…_EMAIL`, `…_IDENTIFIANT` | Votre entreprise, telle qu'elle doit apparaître sur les factures d'abonnement |
| `KENEYASO_DB_POOL`, `KENEYASO_DEMANDES` | Laissez 15 et 60. Avec 4 processeurs : 25 et 100 |
| `KENEYASO_MAIL_…`, `SPRING_MAIL_…` | Facultatif. Nécessaire pour « mot de passe oublié » par e-mail |

Utilisez des secrets **neufs**, pas ceux de votre ordinateur, et gardez une copie de ce fichier dans un endroit sûr.

## 5. Démarrer

```
docker compose up -d --build
docker compose ps
docker compose logs -f application
```

Le premier démarrage crée les tables. Quand le journal affiche `Started SamakeApplication`, ouvrez `https://votre-domaine`.

### Reprendre les données de votre ordinateur (facultatif)

Seulement si elles sont vraies : une base d'essai ne doit pas partir en production.

1. Sur l'ordinateur : `pg_dump --format=custom --no-owner --file=depart.dump keneyaso`
2. Sur le serveur, avant le premier démarrage de l'application :

```
docker compose up -d base
docker compose exec -T base pg_restore -U keneyaso -d keneyaso --no-owner < depart.dump
docker compose up -d --build
docker compose cp images_du_projet/. application:/samake/images_du_projet/
docker compose exec -u root application chown -R keneyaso /samake/images_du_projet
```

(copiez d'abord votre dossier `images_du_projet` dans `backend/` sur le serveur).

## 6. À vérifier le premier jour

- [ ] Le cadenas `https` s'affiche, et `http://` renvoie tout seul vers `https://`.
- [ ] Connexion de la direction ; mot de passe changé.
- [ ] Paramètres de la structure : nom, adresse, téléphone, agrément, logo, cachet.
- [ ] Motifs de consultation, tarifs, médicaments **avec leur prix**, types d'analyse, chambres et lits.
- [ ] Un compte par personne, jamais un compte partagé : c'est ce qui rend le journal utile. Le mot de passe que vous donnez ne sert
      qu'une fois : chacun choisit le sien à sa première connexion.
- [ ] L'heure de chaque ordinateur est juste (sinon le logiciel prévient).
- [ ] Edge, Chrome ou Firefox à jour. Windows 10 ou plus récent, ou un téléphone Android récent ; Windows 7 n'a pas été essayé.
- [ ] Un parcours complet avec un patient d'essai : ticket, caisse, triage, consultation, analyse, pharmacie, reçu imprimé.
- [ ] Note vocale enregistrée puis écoutée depuis un autre téléphone.
- [ ] Wi-Fi coupé sur un poste : créer un ticket, encaisser, remettre le Wi-Fi, vérifier que tout est arrivé.
- [ ] Le lendemain : un fichier `.dump` et un fichier `fichiers-….tar.gz` dans `backend/sauvegardes`.

Chaque poste doit s'être connecté **une fois avec Internet** avant de pouvoir travailler pendant une coupure. Faites cette première
ouverture sur un bon réseau : tout le logiciel se télécharge (1,6 Mo, trois minutes en 2G). Ensuite un poste consomme 3 à 10 Mo par jour.

## 7. Les sauvegardes

Elles se font chaque nuit à 02:00 dans `backend/sauvegardes` et sont gardées 30 jours. **Copiez-les hors du serveur** :
si le serveur est perdu, les sauvegardes restées dessus le sont aussi. Une fois par mois, essayez de restaurer la dernière.
Tout est expliqué dans [SAUVEGARDES.md](SAUVEGARDES.md).

## 8. Mettre à jour

1. Faites une sauvegarde : `docker compose exec sauvegarde sh /sauvegarde-docker.sh maintenant`
2. Construisez comme à l'étape 2, puis remplacez sur le serveur le `.jar`, le contenu de `browser/`, `docker-compose.yml`,
   `deploiement/` et `scripts/`. Ne touchez jamais à `.env` ni à `sauvegardes/`.
3. `docker compose up -d --build --force-recreate application web sauvegarde`
4. Sur chaque poste, fermez puis rouvrez la page (ou Ctrl + F5).

Le serveur s'arrête moins d'une minute ; pendant ce temps, les postes passent en « Hors connexion » et envoient ensuite leurs
saisies tout seuls. Faites-le quand même le soir : le serveur est plus lent pendant ses premières minutes.
Les changements de la base suivent les règles de [MIGRATIONS-BASE.md](MIGRATIONS-BASE.md).

## 9. Coupures de courant et d'Internet

**Le courant du serveur est coupé.** Au retour, tout redémarre seul en une demi-minute. Ce qui était affiché comme enregistré l'est ;
ce qui était en cours part de nouveau, une seule fois. Si le serveur était éteint à 02:00, la sauvegarde se fait dix minutes après le
démarrage. Un onduleur reste nécessaire pour un serveur installé dans une clinique : une coupure brutale peut abîmer un disque.

**Internet est coupé dans une clinique.** Chaque poste continue seul et envoie ses saisies au retour, avec leur vraie heure.
Tant que dure la coupure, un poste ne voit pas ce que les autres saisissent : le patient passe de l'un à l'autre avec son ticket imprimé,
et chacun le note sur son poste (la caisse refait le ticket, le médecin ouvre une nouvelle consultation). Au retour, les morceaux d'une même
visite se rejoignent seuls : même patient, même motif, même journée. Pour un nouveau patient, il faut le même nom et le même téléphone partout ;
sinon deux fiches sont créées, et l'administrateur les réunit avec « Fusionner deux fiches ». Le triage et les demandes d'analyses, qui
partent d'un ticket, se notent sur papier s'il a été fait sur un autre poste.
Un routeur 4G avec une carte SIM de secours, d'un autre opérateur, évite la plupart de ces coupures.

**Un poste s'éteint pendant une saisie.** Le texte non enregistré est proposé à la même personne, pour le même patient, quand elle revient.

**Le serveur répond mais pas la base.** Les postes se comportent comme pendant une coupure : la saisie est gardée puis renvoyée.

## 10. S'entraîner sur son ordinateur Windows

La même installation tourne dans Ubuntu (WSL), dans `/opt/keneyaso`, avec `KENEYASO_DOMAINE=keneyaso.localhost`.

- Démarrer, et garder la fenêtre ouverte : `wsl -d Ubuntu-24.04 -u root -- sleep infinity`
- Ouvrir : `https://keneyaso.localhost`. Le navigateur prévient que le certificat est inconnu : normal ici, il est fabriqué
  par l'ordinateur. Sur le vrai serveur, un certificat reconnu est demandé automatiquement.
- Arrêter : `wsl --terminate Ubuntu-24.04`. Les données restent.

## 11. L'application mobile des patients

```
flutter build apk --release --dart-define=API_BASE_URL=https://votre-domaine
```

Sans ce réglage, elle cherche le serveur sur votre ordinateur.

## 12. Si quelque chose ne va pas

| Ce que vous voyez | Quoi regarder |
|---|---|
| Pas de `https` ou certificat refusé | Le nom de domaine pointe-t-il vers le serveur ? Ports 80 et 443 ouverts ? `docker compose logs web` |
| Page blanche | Le dossier `browser` contient-il `index.csr.html`, `sw.js` et `coquille.json` ? |
| « Serveur indisponible » | `docker compose logs --tail=100 application` |
| Connexion plateforme refusée | Le hash est-il entre apostrophes ? L'heure du serveur est-elle juste ? (`date`) |
| « Trop de tentatives » à la connexion | Un mot de passe faux répété depuis la même clinique. Attendez quelques minutes |
| « Le serveur redémarre » qui dure plus de deux minutes | `docker compose ps`, puis `docker compose logs --tail=100 base` |
| Disque plein | `df -h`, puis déplacez les vieilles sauvegardes hors du serveur |
