# Assistant d'automatisation par intention

L'assistant oriente l'utilisateur dans ses parcours métier à partir d'une phrase libre :

- créer un ticket de consultation ;
- enregistrer un nouveau patient (puis enchaîner sur son ticket) ;
- créer un motif de consultation (nom et prix) ;
- créer un compte du personnel (direction seulement) : chaque rôle est expliqué au moment du choix, droits en plus possibles (« qui peut aussi voir les dépenses »), mot de passe provisoire affiché une fois et à changer à la première connexion ;
- « fais-le pour moi » après une explication : l'assistant lance l'action s'il sait la faire, sinon il le dit et ouvre l'écran ; « que sais-tu faire ? » liste ses actions ;
- saisir une dépense (montant, catégorie reconnue à partir des mots du quotidien : « gasoil », « courant », « gardien »…, objet), puis la valider, la rejeter ou la payer, avec les mêmes droits et règles que l'écran Dépenses ;
- expliquer où et comment faire chacune des 35 fonctions de l'application (`CatalogueFonctions`), selon les droits de la personne ;
- suivre un ticket, une dépense ou l'abonnement ;
- auditer la structure ;
- guider le promoteur.

Il ne charge aucun modèle de langue et n'appelle aucune API d'IA.

## Architecture (package `Gestion.Clinique.Samake.Assistant`)

| Composant | Rôle |
|---|---|
| `IntentClassifier` | Classe l'intention par le plus proche exemple et le centroïde de chaque intention (similarité cosinus), avec des règles de mots-clés. Il renvoie `confiance`, `seuil`, `ambigu` et les alternatives. |
| `EncodeurTexte` / `EncodeurHache` | Vecteurs creux TF-IDF : mots racinisés, paires de mots et trigrammes de caractères (tolérance aux fautes), hachés sur 2^18 dimensions. Un encodeur ONNX peut le remplacer en déclarant un autre bean `EncodeurTexte`. |
| `EntityExtractor` | Assainit l'entrée, puis extrait par regex bornées et validateurs stricts : dates, n° de dossier `KY-AAAA-NNNNN`, téléphone malien, n° de ticket, n° de dépense `DEP-AAAA-NNNNN`, nom, choix, oui/non. Il signale les entrées suspectes. |
| `WorkflowStateMachine` | Fait avancer chaque conversation : COLLECTE → CHOIX → CONFIRMATION → fin. Elle gère l'annulation, l'expiration, le nombre d'échanges borné et le repli sur des choix. |
| `Parcours*` | Contenu de chaque parcours : `ParcoursConsultation` (écrit via `TicketService`), `ParcoursStatut`, `ParcoursAudit`, `ParcoursGuide`. |
| `ParcoursPatient`, `ParcoursMotif`, `InscriptionPatient` | Enregistrement d'un patient (mêmes règles que l'écran Patients) et création d'un motif, chacun avec confirmation. Un patient introuvable pendant un ticket propose de l'enregistrer, puis le ticket reprend. |
| `ParcoursDepense`, `ParcoursDecisionDepense` | Saisie d'une dépense via `DepenseService.creer` (validée d'office sous le seuil) ; validation, rejet (motif) ou paiement (mode, référence) via `DepenseService`. Sans numéro, l'assistant propose les dépenses en attente. |
| `ParcoursPersonnel`, `CreationPersonnel` | Compte du personnel avec les règles de l'écran Personnel (rôle système, e-mail/identifiant uniques, département, droits du rôle + droits demandés sauf interdits). `CatalogueFonctions.ACTIONS` relie chaque écran à l'action que l'assistant sait faire. |
| `CatalogueFonctions`, `ParcoursAide` | Les écrans de l'application avec leur marche à suivre et leurs droits. Une question « comment… / où… » montre l'écran ; un écran interdit n'est jamais proposé en lien. |
| `ClinicAuditEngine` | Règles pondérées. Les règles **vérifiées** sont évaluées sur la base (`CollecteurAudit`, comptages seulement). Les règles **déclarées** reposent sur les réponses oui/non. Une règle sans donnée reste « non évaluée » et n'est jamais comptée comme conforme. |
| `SessionsAssistant`, `LimiteurDebit`, `JournalAssistant` | Sessions en mémoire bornées, limite de débit par utilisateur, journal sans donnée sensible. |

Changement de sujet : en cours de parcours, une phrase qui demande clairement autre chose (« non, je parle de… ») abandonne la demande en cours et démarre la nouvelle.

## Compréhension (décembre 2026)

- `Concepts` ajoute des jetons de famille (créer, patient, ticket, argent, dépense, moyen de paiement, personnel) avant la classification, pour les exemples comme pour la question. Les règles lisent le texte enrichi.
- `CatalogueFonctions` ajoute un bonus aux mots distinctifs, c'est-à-dire présents dans au plus deux fonctions. Les mots de question passe-partout (`GENERIQUES`) en sont exclus, et le bonus ne compte que si la ressemblance de base atteint au moins 0,12.
- `WorkflowStateMachine` traite les cas suivants avant le parcours d'action :
  - les pièges ;
  - les salutations, remerciements et au revoir ;
  - les conseils médicaux, refusés ;
  - « que sais-tu faire » ;
  - « fais-le pour moi » ;
  - les suppressions, refusées.
- `ParcoursRetour` (REPORT_FEEDBACK) envoie un problème ou une idée à Keneyaso après confirmation. Le service correspondant est `Retour/RetourService`.
- La méthode d'évaluation et les scores sont dans `docs/EVALUATION-ASSISTANT.md`.

## API

| Méthode | Route | Accès |
|---|---|---|
| POST | `/api/assistant/message` `{message?, action?: ENVOYER\|CHOISIR\|CONFIRMER\|ANNULER, choix?, jeton?}` | personnel d'une structure (pas les patients) |
| GET | `/api/assistant/audit/questions` | direction (ADMIN) |
| POST | `/api/assistant/audit` `{reponses: {CODE: OUI\|NON\|NE_SAIT_PAS}}` | direction |
| GET | `/api/assistant/guide` | direction |
| GET | `/api/assistant/statistiques?jours=30` | direction |

## Sécurité

- **Identité et droits.** L'identité vient du jeton JWT : jamais du message. Les droits de chaque parcours sont vérifiés à l'entrée **et** juste avant l'exécution, en tenant compte des modules actifs.
- **Contrôle d'accès objet (IDOR).** Les objets sont relus dans la structure courante grâce au filtrage `@TenantId`. Le client n'envoie jamais d'identifiant interne, seulement le numéro d'une option gardée sur le serveur. Un ticket d'une autre structure répond « introuvable ».
- **Actions sensibles.** Elles s'exécutent uniquement sur `CONFIRMER`, avec un jeton aléatoire de 128 bits à usage unique, comparé en temps constant. Un « oui » écrit ou une instruction glissée dans un message n'exécute jamais rien.
- **Entrées.**
  - Le message est limité à 500 caractères et le corps HTTP à 16 Ko.
  - Le texte est normalisé en NFKC et débarrassé des caractères de contrôle et invisibles.
  - Il n'y a pas de SQL dynamique : toutes les requêtes sont paramétrées.
  - Les valeurs libres d'un message suspect sont ignorées.
  - Il n'y a pas de LLM, donc l'injection d'instructions n'a aucun effet.
- **HTTP.**
  - Chaque utilisateur est limité à 30 requêtes par minute ; au-delà, la réponse est 429 avec `Retry-After`.
  - Les réponses portent `Cache-Control: no-store`, `Content-Security-Policy: default-src 'none'` et `Referrer-Policy: no-referrer`.
  - Les erreurs renvoient un message court, sans pile d'appels.
  - Le CORS reste celui de l'application (`KENEYASO_CORS_ORIGINS`).
- **Journal.**
  - Il enregistre l'utilisateur (identifiant interne), le rôle, l'intention, le statut, la confiance, la durée, les **types** d'entités reconnues et l'indicateur d'entrée suspecte.
  - Il n'enregistre jamais le message, un nom ou une valeur extraite.
  - Chaque ligne est rattachée à sa structure.

## Mémoire et performance (VPS KVM 2 : 2 vCPU, 8 Go)

- L'index d'intentions occupe environ 120 phrases, soit quelques centaines de Ko.
- Une classification prend une fraction de milliseconde, vérifiée par un test sous 5 ms.
- Les sessions sont limitées à 2000 et expirent après 10 minutes, soit moins de 10 Mo dans le pire cas.
- Aucune dépendance n'a été ajoutée au `pom.xml`.
- Le `dockerfile` borne maintenant la JVM : `JAVA_OPTS` vaut par défaut `-Xmx768m`. Sans cette option, Java pouvait réserver 2 Go.

## Variables d'environnement (toutes facultatives)

| Variable | Défaut | Effet |
|---|---|---|
| `KENEYASO_ASSISTANT_SEUIL` | 0.40 | Confiance minimale pour reconnaître une intention |
| `KENEYASO_ASSISTANT_MARGE` | 0.06 | Écart minimal entre les deux meilleures intentions, sinon la demande est jugée ambiguë |
| `KENEYASO_ASSISTANT_DEBIT_PAR_MINUTE` | 30 | Requêtes par minute et par utilisateur |
| `KENEYASO_ASSISTANT_SESSION_MINUTES` | 10 | Expiration d'une conversation inactive |
| `KENEYASO_ASSISTANT_SESSIONS_MAX` | 2000 | Sessions simultanées au plus |
| `KENEYASO_ASSISTANT_MESSAGE_MAX` | 500 | Longueur maximale d'un message |
| `JAVA_OPTS` (Docker) | `-Xms256m -Xmx768m …` | Mémoire de la JVM |

## Tests

`src/test/resources/assistant-questions.txt` liste des questions telles que le personnel les pose (fautes, sans accents) avec la réponse attendue ; `AssistantIntegrationTest.questionsReellesDuPersonnel` les rejoue toutes. Ajoutez-y chaque question mal comprise signalée par un utilisateur.

```
./mvnw test -Dtest="IntentClassifierTest,EntityExtractorTest,ClinicAuditEngineTest,WorkflowStateMachineTest,AssistantIntegrationTest"
```
