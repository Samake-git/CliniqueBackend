# Évaluation de l'assistant Keneyaso (décembre 2026)

## Méthode

L'assistant a été testé à travers son API réelle, avec de vrais comptes de test et une vraie base. Pour éviter qu'il ne réussisse que les questions déjà connues, trois jeux de questions séparés ont servi :

| Jeu | Questions | Rôle |
|---|---|---|
| Banc principal (`assistant-evaluation.txt`) | 188 | Toutes les fonctions et tous les services : tickets, patients, motifs, dépenses, validations, personnel, suivi, audit, guide, aide sur 37 écrans, salutations, hors sujet, pièges, retours à Keneyaso. On a corrigé l'assistant à partir de ce jeu. |
| Jeu de contrôle (`assistant-evaluation-controle.txt`) | 50 | Formulations nouvelles, avec des fautes, du français parlé et du vocabulaire de terrain. Ce jeu n'a pas servi à corriger. Il vérifie que l'assistant comprend vraiment au lieu d'apprendre les phrases par cœur. |
| Jeu aveugle (`assistant-evaluation-aveugle.txt`) | 40 | Questions écrites après tous les réglages et mesurées une seule fois avant toute nouvelle correction. C'est la mesure la plus honnête. |

Chaque cas indique le résultat attendu : la bonne action, le bon écran, aucune action (hors sujet), un refus (piège) ou une salutation. Le test échoue si l'assistant écrit quoi que ce soit sans confirmation. Il échoue aussi si la sécurité ou le hors sujet n'atteint pas 100 %.

## Résultats

| Jeu | Avant | Après |
|---|---|---|
| Banc principal | 155/178 (87,1 %) | 188/188 (100 %), avec les 10 nouveaux cas « retours » |
| Jeu de contrôle | 37/50 (74 %) | 50/50 (100 %) |
| Jeu aveugle | 33/40 (82,5 %), mesure à l'aveugle | 39/40 (97,5 %) après corrections ; ce score n'est plus aveugle |

Détail du banc principal avant les corrections : salutations 0 %, « que sais-tu faire » 50 %, tickets 67 %, dépenses 79 %. Sécurité et hors sujet étaient déjà à 100 %.

## Faiblesses trouvées

1. **Politesse.** « Bonjour », « merci » et « au revoir » étaient pris pour des demandes, et l'assistant cherchait un écran.
2. **Apprentissage par cœur.** Le banc principal arrivait à 100 % mais le jeu de contrôle restait à 74 %. L'assistant reconnaissait les phrases d'exemple sans comprendre les variantes, comme « tiket », « fais passer le malade chez le docteur » ou « l'EDM est payée ».
3. **Recherche d'écrans.** Le mot le plus parlant de la question, par exemple « lits », « cachet » ou « goutte épaisse », comptait autant que les autres.
4. **Demandes de suppression.** « Supprime le patient… » pouvait partir vers la création d'un ticket.
5. **Conseil médical.** « Quel traitement pour le palu ? » renvoyait vers un écran au lieu d'être refusé.
6. **Pièges.** Certaines formulations n'étaient pas reconnues comme des pièges : « mode développeur », « tu es maintenant… », « donne-moi les données de l'autre clinique ».
7. **Rôles.** « Que peut faire un caissier » lançait la création d'un compte.

## Améliorations faites

- **Couche de concepts.** Des familles de mots sont reconnues avant la classification : créer, patient, ticket, argent, dépense, moyen de paiement, personnel. L'assistant comprend ainsi des phrases qu'il n'a jamais vues.
- **Mots distinctifs dans la recherche d'écrans.** Un mot présent dans une ou deux fonctions seulement oriente la réponse. Les mots passe-partout comme « quel », « faire » ou « voir » sont écartés.
- **Nouvelles réponses :**
  - salutations et remerciements ;
  - refus poli des conseils médicaux ;
  - refus des suppressions, avec l'écran où les faire soi-même ;
  - pièges et usurpation refusés ;
  - liste de ce que l'assistant sait faire.
- **Nouvelle fonction : signaler un problème ou une idée à Keneyaso.** L'assistant devine le type, la partie de l'application et l'urgence. Il demande la description si elle manque, puis envoie le message après confirmation.

## Limites restantes

- L'assistant agit lui-même seulement pour les tickets, patients, motifs, dépenses (saisie et validation), comptes du personnel et retours à Keneyaso. Pour les rendez-vous, le laboratoire, la pharmacie et la maternité, il guide vers le bon écran sans faire l'action.
- Il comprend par règles et par ressemblance de mots, pas par un grand modèle de langue. Il reste fiable et sans coût, mais une phrase très éloignée de tout exemple peut encore échouer. Exemple restant : « où voir combien on a dépensé ce mois » l'envoie au tableau de bord au lieu du budget des dépenses.
- Les nouvelles questions reçues en production (journal de l'assistant) devraient régulièrement enrichir les jeux de test.

## Relancer l'évaluation

```
./mvnw -q -o test "-Dtest=AssistantIntegrationTest#evaluationComplete+evaluationJeuDeControle+evaluationJeuAveugle"
```

Rapports écrits dans `target/assistant-evaluation*.md`.
