# Keneyaso — Gestion des établissements de santé

**Une plateforme de gestion clinique conçue pour les établissements de santé au Mali.**

Keneyaso relie les équipes de soins, l’accueil, la caisse et les services médicaux dans un même environnement de travail. La plateforme comprend une API Spring Boot, une interface web Angular et un portail patient Flutter.

## Parcours et services

| Service | Fonctionnalités |
| --- | --- |
| Accueil et patients | Inscription, recherche, dossiers et fusion de doublons |
| Consultations | Passage du patient, prescriptions et suivi |
| Laboratoire | Catalogue d’analyses, valeurs de référence, validation et comptes rendus |
| Caisse | Encaissements, reçus, sessions et clôtures |
| Maternité | Suivi prénatal, dossier obstétrical, accouchement et suivi postnatal |
| Soins et hospitalisation | Fiches de soins, transmissions et séjours |
| Pharmacie et vaccination | Prescriptions, délivrance et suivi vaccinal |
| Administration | Personnel, permissions par service, abonnements et rapports |

## Architecture

```mermaid
flowchart LR
  Web[Web Angular] --> API[API Spring Boot]
  Mobile[Portail Flutter] --> API
  API --> DB[(PostgreSQL)]
```

## Dépôts

- [Backend Spring Boot](https://github.com/Samake-git/CliniqueBackend)
- [Interface web Angular](https://github.com/Samake-git/GestionClinique)
- [Application Flutter](https://github.com/Samake-git/CliniqueFlutter)

## Démarrage local

### API

Installer Java 21, Maven et PostgreSQL. Créer une base `keneyaso` et définir les variables dans l’environnement ou dans un fichier local `.env.properties` ignoré par Git.

```powershell
$env:SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/keneyaso"
$env:SPRING_DATASOURCE_USERNAME="keneyaso"
$env:SPRING_DATASOURCE_PASSWORD="<mot-de-passe>"
$env:KENEYASO_JWT_SECRET="<secret-base64-de-32-octets-minimum>"
mvn spring-boot:run
```

Flyway applique les migrations PostgreSQL au démarrage. Voir les guides de migration et de sauvegarde dans `docs/` du backend.

### Web

Installer Node.js compatible avec Angular 21, puis dans le dépôt web

```powershell
npm ci
npm start
```

### Mobile

Installer Flutter et démarrer l’API. Pour un émulateur Android

```powershell
flutter pub get
flutter run --dart-define=API_BASE_URL=http://10.0.2.2:8080
```

Pour un appareil physique, utiliser une adresse de l’API accessible depuis le téléphone. En production, configurer une URL HTTPS.

## Vérification

```powershell
# Backend
mvn test
# Web
npm run build
# Flutter
flutter test
```

Les tests backend peuvent nécessiter une base de test configurée. Consulter les guides propres à chaque dépôt pour les paramètres et parcours de démonstration.

## Données et exploitation

Configurer les secrets hors du dépôt. Les sauvegardes PostgreSQL et leur restauration sont documentées dans `docs/SAUVEGARDES.md` du backend. Utiliser des données fictives pour les démonstrations et protéger les sauvegardes contenant des dossiers patients.
