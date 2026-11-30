# Keneyaso · Guide de démarrage et de gestion des accès

Le web est destiné au personnel. L’application Flutter permet aux patients de consulter leur dossier et de suivre leurs rendez-vous.

## Démarrer une démonstration sur Windows

Installez Java 21, Maven, Node.js 22 et PowerShell 7. Ouvrez PowerShell dans le dossier `backend`. Ces commandes démarrent un backend avec une base en mémoire et créent un administrateur pour la démonstration. Les comptes et les données de cette base sont effacés à l’arrêt du serveur.

```powershell
$env:KENEYASO_JWT_SECRET = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$env:KENEYASO_ADMIN_EMAIL = 'admin@example.test'
$env:KENEYASO_ADMIN_PASSWORD = Read-Host 'Mot de passe du premier administrateur' -MaskInput
$env:SPRING_DATASOURCE_URL = 'jdbc:h2:mem:keneyaso-demo;MODE=MySQL'
$env:SPRING_DATASOURCE_USERNAME = 'sa'
$env:SPRING_DATASOURCE_PASSWORD = ''
$env:SPRING_JPA_HIBERNATE_DDL_AUTO = 'create-drop'
mvn '-Dspring-boot.run.useTestClasspath=true' spring-boot:run
```

Dans un autre PowerShell, ouvrez le dossier `frontend` et lancez ces commandes.

```powershell
npm.cmd ci
npm.cmd start
```

Ouvrez [Keneyaso en local](http://localhost:4200) et connectez-vous avec l’adresse et le mot de passe choisis. Au premier démarrage, créez au moins un département depuis **Départements** pour pouvoir créer des comptes du personnel.

Si le port 8080 est pris, définissez `$env:SERVER_PORT = '18080'` avant de démarrer le backend et `$env:KENEYASO_API_TARGET = 'http://127.0.0.1:18080'` avant de démarrer le web. Pour tester Flutter avec ce port, transmettez l’adresse mise à jour dans `API_BASE_URL`.

## Donner accès à un service

1. Ouvrez **Comptes du personnel**, puis choisissez **Ajouter un compte** ou **Modifier** dans la liste.
2. Renseignez l’identité et choisissez le rôle et le département. Pour créer un compte, communiquez le mot de passe initial par un canal distinct.
3. Dans **Droits d’accès**, sélectionnez **Choisir les droits par service** ou **Utiliser les droits du rôle**. Cochez les actions nécessaires dans chaque service.
4. Enregistrez. Les autorisations prennent effet dès la prochaine requête à l’API. Le menu web actualise les droits au prochain changement de page.

| Besoin | Droits à cocher |
| --- | --- |
| Consulter la file d’attente | **Accueil et tickets** → Consulter |
| Créer et modifier des tickets | **Accueil et tickets** → Consulter, Créer, Modifier |
| Saisir une nouvelle consultation | **Consultations** → Consulter, Créer et **Patients** → Consulter pour sélectionner le patient |
| Encaisser un ticket | **Accueil et tickets** → Consulter et **Caisse** → Consulter, Encaisser |
| Encaisser une analyse | **Laboratoire** → Consulter et **Caisse** → Consulter, Encaisser |

Un compte personnalisé utilise les cases enregistrées. Un compte personnalisé avec toutes les cases décochées peut se connecter, mais les services métier lui sont fermés. Le compte administrateur gère les comptes et possède tous les droits. L’accès au portail patient se gère dans **Patients** et porte sur le dossier du patient connecté.

Le droit **Caisse** → **Annuler un encaissement** est appliqué par l’API. L’écran web permet actuellement d’encaisser et d’imprimer des reçus.

Pour vérifier un compte, connectez-vous avec ce compte dans une fenêtre privée. Vérifiez que les écrans autorisés apparaissent. Puis retirez un droit depuis le compte administrateur et rechargez l’écran dans la fenêtre privée.

## Conserver des données de développement

Créez une base MySQL et un utilisateur dédié qui n’a accès qu’à cette base. Configurez `SPRING_DATASOURCE_URL` avec l’adresse JDBC, `SPRING_DATASOURCE_USERNAME` et `SPRING_DATASOURCE_PASSWORD` avant d’exécuter `mvn spring-boot:run`. En développement, `SPRING_JPA_HIBERNATE_DDL_AUTO=update` permet à Hibernate d’ajouter les tables et colonnes. Sur une base existante, répétez la mise à jour sur une copie restaurée et vérifiez les droits des comptes avant de l’appliquer.

Définissez `KENEYASO_JWT_SECRET` avec une clé Base64 d’au moins 32 octets. La clé doit rester stable entre les redémarrages. Un changement impose une nouvelle connexion. Les variables `KENEYASO_ADMIN_EMAIL` et `KENEYASO_ADMIN_PASSWORD` servent à créer le premier administrateur. Si un administrateur existe déjà, modifiez son mot de passe via le compte existant. Révoquez les anciennes clés et identifiants publiés avant d’utiliser un environnement avec de vraies données.

Les courriels sont désactivés par défaut. Pour un environnement qui en a besoin, configurez `KENEYASO_MAIL_ENABLED`, `KENEYASO_MAIL_FROM` et les variables SMTP déclarées dans `src/main/resources/application.properties`. Pour autoriser Flutter Web sur une autre adresse, indiquez les origines complètes, séparées par des virgules, dans `KENEYASO_CORS_ORIGINS`.

## Vérifier le backend

Exécutez `mvn test` depuis `backend`. Le test d’intégration utilise une base H2 en mémoire et des comptes fictifs. Il vérifie qu’un compte peut consulter les tickets avec le droit correspondant, qu’il ne peut ni encaisser ni écrire sans autorisation et qu’une révocation s’applique à une session déjà ouverte.

Le principe des droits par action s’inspire des politiques IAM. [Politiques et autorisations IAM](https://docs.aws.amazon.com/fr_fr/IAM/latest/UserGuide/access_policies.html)
