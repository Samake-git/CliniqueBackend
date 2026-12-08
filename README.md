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

Dans **Caisse**, accordez séparément les droits de consultation, de facturation, d’encaissement et d’annulation.

## Reprendre un ticket d’accueil en consultation

1. Dans **Accueil et tickets**, recherchez un patient par nom, prénom ou téléphone, puis sélectionnez le bon dossier. Si le patient est nouveau, créez sa fiche dans **Patients** ou demandez à une personne habilitée de le faire.
2. Choisissez le motif, vérifiez le téléphone et créez le ticket. Pour un ancien ticket marqué **À associer**, utilisez **Modifier le ticket** pour le rattacher à un patient.
3. Depuis la liste, le soignant choisit **Ouvrir en consultation**. Le patient est repris du ticket. L’enregistrement de la consultation clôt le ticket et empêche de créer une seconde consultation à partir de celui-ci.

La recherche d’identité depuis l’accueil demande le droit de créer ou modifier des tickets. Le soignant doit pouvoir consulter les tickets et consulter et créer des consultations. Les consultations indépendantes restent disponibles depuis le menu **Consultations** avec le droit **Patients** → **Consulter**.

## Saisir et transmettre le triage

1. Pour l’infirmier, cochez **Accueil et tickets** → **Consulter** et **Triage et soins infirmiers** → **Consulter**, **Créer** et, si nécessaire, **Modifier**. Pour un compte soignant dont les droits sont personnalisés, ajoutez **Triage et soins infirmiers** → **Consulter**.
2. Dans **Accueil et tickets**, ouvrez **Triage et soins** sur le ticket rattaché au patient. Saisissez la priorité choisie par l’équipe, les constantes disponibles, les observations et les soins réalisés. Les constantes non relevées peuvent rester vides.
3. Pour rectifier une saisie avant la clôture du ticket, choisissez **Corriger la fiche** et renseignez le motif. Les versions précédentes conservent leurs valeurs, leur date et le compte qui les a enregistrées.
4. Ouvrez la consultation depuis le même ticket. Le triage est visible en lecture seule pour les comptes habilités. Une fois la consultation enregistrée, la fiche reste accessible en lecture seule.

## Facturer et encaisser une visite

1. Ouvrez **Facturation et caisse** et cherchez la visite par patient ou numéro de ticket. Vous pouvez aussi ouvrir la caisse depuis un ticket associé à un patient.
2. Créez la facture. Le motif du ticket fournit la première ligne et son tarif en FCFA. Ajoutez ou retirez les autres actes avant le premier règlement. La saisie des tarifs demande le droit **Créer une facture et modifier ses lignes**.
3. Enregistrez le montant reçu et son mode, puis imprimez le reçu. Plusieurs règlements peuvent solder une facture. Le serveur refuse un montant supérieur au reste à payer.
4. Avec le droit d’annuler, saisissez le motif de l’annulation. Le montant cesse d’être compté comme encaissé. L’historique garde le montant, le mode, la date et le compte à l’origine de l’opération.

Les paiements Mobile Money, carte et virement sont saisis en caisse après réception. Une annulation ici corrige l’écriture enregistrée. Le remboursement éventuel se traite via le mode de paiement utilisé. Les anciennes analyses sans consultation restent dans leur circuit historique.

## Demander, valider et facturer une analyse

1. Depuis une consultation ouverte avec un ticket, choisissez **Analyses de la visite** et sélectionnez l’examen. Le patient, la visite et le tarif du catalogue sont repris automatiquement.
2. Dans **Demandes du laboratoire**, ouvrez la fiche, identifiez le prélèvement et enregistrez l’acceptation de l’échantillon. Sélectionnez la référence applicable puis saisissez les mesures. **Vérifier le classement** permet de relire le résultat avant transmission.
3. Un compte doté de **Laboratoire** → **Configurer les références, valider et rectifier les comptes rendus** contrôle la saisie et publie le compte rendu. Le portail patient affiche les résultats de la version en vigueur. Un rectificatif conserve la version précédente.
4. En caisse, ouvrez la facture de la visite et cliquez sur **Ajouter à la facture** dans les analyses validées. Le tarif d’origine est repris et une seconde tentative ne crée pas de doublon. Vous pouvez ajouter une analyse après un premier règlement sans modifier les lignes déjà facturées.

### Importer les valeurs de référence du laboratoire

1. Dans **Laboratoire → Valeurs de référence**, choisissez le type d’analyse puis téléchargez le modèle CSV.
2. Ouvrez le modèle dans Excel ou LibreOffice. Gardez l’en-tête, une ligne par paramètre et contexte, puis enregistrez en CSV UTF-8 avec point-virgule. Les décimales peuvent utiliser une virgule ou un point. Le fichier peut contenir jusqu’à 50 lignes et peser jusqu’à 64 Kio. Saisissez chaque champ sur une seule ligne.
3. Utilisez `QUANTITATIVE` pour une référence avec borne basse, borne haute ou les deux. Les seuils critiques sont facultatifs. Utilisez `QUALITATIVE` pour une réponse attendue et `TEXTE` pour une référence sans classement automatique. La source ou révision de procédure est obligatoire pour les deux formats structurés.
4. Sélectionnez le fichier, relisez l’aperçu, puis cliquez sur **Ajouter au brouillon** et **Enregistrer les références**. Pour remplacer une ligne existante, retirez-la d’abord du brouillon. Les comptes rendus publiés gardent les références utilisées lors de leur validation.

## Réceptionner un lot et délivrer une ordonnance

1. Accordez les droits nécessaires dans **Pharmacie et stock**. La lecture, la réception de lots, la délivrance et la correction d’une écriture ont des droits distincts.
2. Dans **Stock des lots**, réceptionnez un lot avec le nom du produit, sa présentation, son numéro, sa date de péremption et sa quantité. Utilisez la même unité de comptage pour la réception et la remise.
3. Dans **Délivrance**, ouvrez l’ordonnance par son numéro ou utilisez **Ouvrir en pharmacie** dans les prescriptions. Pour chaque ligne, comparez l’ordonnance à la présentation et saisissez la quantité totale prévue, puis la quantité effectivement remise. Le stock et le solde de la ligne sont mis à jour ensemble.
4. Pour une erreur de saisie, corrigez le mouvement avec un motif seulement si la quantité correspondante est restée en stock. L’écriture corrigée reste dans l’historique. Ce bouton ne gère pas la réintégration de médicaments retournés.

Cette version gère une réception initiale par combinaison produit, présentation et numéro de lot. Les réceptions complémentaires d’un même lot, les achats fournisseurs et la facturation des médicaments restent à traiter.

Pour vérifier un compte, connectez-vous avec ce compte dans une fenêtre privée. Vérifiez que les écrans autorisés apparaissent. Puis retirez un droit depuis le compte administrateur et rechargez l’écran dans la fenêtre privée.

## Conserver des données de développement

Créez une base MySQL et un utilisateur dédié qui n’a accès qu’à cette base. Configurez `SPRING_DATASOURCE_URL` avec l’adresse JDBC, `SPRING_DATASOURCE_USERNAME` et `SPRING_DATASOURCE_PASSWORD` avant d’exécuter `mvn spring-boot:run`. En développement, `SPRING_JPA_HIBERNATE_DDL_AUTO=update` permet à Hibernate d’ajouter les tables et colonnes. Sur une base existante, répétez la mise à jour sur une copie restaurée et vérifiez les droits des comptes avant de l’appliquer.

Définissez `KENEYASO_JWT_SECRET` avec une clé Base64 d’au moins 32 octets. La clé doit rester stable entre les redémarrages. Un changement impose une nouvelle connexion. Les variables `KENEYASO_ADMIN_EMAIL` et `KENEYASO_ADMIN_PASSWORD` servent à créer le premier administrateur. Si un administrateur existe déjà, modifiez son mot de passe via le compte existant. Révoquez les anciennes clés et identifiants publiés avant d’utiliser un environnement avec de vraies données.

Les courriels sont désactivés par défaut. Pour un environnement qui en a besoin, configurez `KENEYASO_MAIL_ENABLED`, `KENEYASO_MAIL_FROM` et les variables SMTP déclarées dans `src/main/resources/application.properties`. Pour autoriser Flutter Web sur une autre adresse, indiquez les origines complètes, séparées par des virgules, dans `KENEYASO_CORS_ORIGINS`.

## Vérifier le backend

Exécutez `mvn test` depuis `backend`. Le test d’intégration utilise une base H2 en mémoire et des comptes fictifs. Il vérifie qu’un compte peut consulter les tickets avec le droit correspondant, qu’il ne peut ni encaisser ni écrire sans autorisation et qu’une révocation s’applique à une session déjà ouverte.

Le principe des droits par action s’inspire des politiques IAM. [Politiques et autorisations IAM](https://docs.aws.amazon.com/fr_fr/IAM/latest/UserGuide/access_policies.html)

## Structures et administration de la plateforme

Les entités métier racines portent un `tenant_id`. Hibernate limite les requêtes à la structure de la session, et les chargements directs et relations sont contrôlés. Les collections et sous-types héritent du rattachement de leur propriétaire. Les emails des comptes restent uniques dans la plateforme.

Au démarrage, `StructureSchemaMigration` ajoute le rattachement aux tables historiques existantes avant Hibernate. Les lignes historiques sont affectées à la structure 1, Keneyaso. Cette reprise suppose une base initialement utilisée par une seule structure. Tester cette migration sur une copie MySQL restaurée avant utilisation en production. Le script manuel `001_structure.sql` correspond à l'ancien socle et ne doit pas être rejoué sur un schéma déjà créé.

La connexion plateforme utilise des identifiants indépendants des comptes cliniques. Définir `KENEYASO_PLATFORM_EMAIL` et `KENEYASO_PLATFORM_PASSWORD_HASH` avec un hash BCrypt, puis choisir « Plateforme » sur la page de connexion. Après connexion, ouvrir « Structures et abonnements » dans le menu. L'écran crée une structure et son premier administrateur dans une transaction, puis permet de définir les modules, la suspension et la date d'expiration. Une expiration vide correspond à une activation sans échéance. Les tarifs mensuels par module sont configurables par la plateforme ; en l'absence d'un tarif, le total est indiqué « À définir ». L'activation suit la décision de l'administrateur plateforme après encaissement manuel : aucune passerelle de paiement ni facture d'abonnement n'est intégrée à ce stade.

Les modules disponibles couvrent accueil/caisse/triage, consultations/prescriptions, laboratoire, pharmacie et rendez-vous. Les API vérifient l'activation à chaque requête. Les menus et widgets utilisent les permissions effectives recalculées à la navigation. Après cette mise à jour, les anciennes sessions doivent se reconnecter pour recevoir un jeton lié à leur structure.

Les fichiers historiques restent dans `images_du_projet`. Les nouvelles structures utilisent des sous-dossiers distincts. Les paramètres officiels, le logo et le cachet PNG sont modifiables dans « Paramètres de la structure ». Ces éléments apparaissent sur les comptes rendus de laboratoire, les ordonnances, les factures et les reçus imprimés depuis l'interface web. Les fichiers sont lus avec les droits du compte connecté ; chaque structure dispose de son espace de stockage.
