package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.CatalogueFonctions.Trouvee;
import Gestion.Clinique.Samake.Assistant.Dialogue.Contexte;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** L'assistant sait où se trouve chaque fonction de l'application, et ne l'indique qu'à qui peut l'ouvrir. */
class CatalogueFonctionsTest {
    private final CatalogueFonctions catalogue = new CatalogueFonctions();
    private final Contexte admin = new Contexte(1, "ADMIN", 1, Set.of(), EnumSet.allOf(ModuleStructure.class));
    private final Contexte laborantin = new Contexte(2, "LABORANTIN", 1, Set.of("LABORATOIRE.READ"), EnumSet.allOf(ModuleStructure.class));

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', value = {
        "comment encaisser un paiement|CAISSE",
        "comment saisir une dépense|DEPENSE_SAISIR",
        "où on ajoute un médicament dans le stock|PHARMA_STOCK",
        "comment créer un compte pour un infirmier|PERSONNEL",
        "comment donner des droits à un utilisateur|DROITS",
        "comment hospitaliser un patient|HOSPITALISER",
        "comment imprimer le compte rendu d'analyse|LABO_IMPRESSION",
        "où changer le logo de la clinique|STRUCTURE",
        "comment prendre un rendez-vous|RENDEZ_VOUS",
        "enregistrer un accouchement|MATERNITE_ACCOUCHEMENT",
        "le patient a oublié son mot de passe|PATIENT_ACCES",
        "changer le prix de la consultation|MOTIFS",
        "réimprimer un reçu|RECU",
        "où voir combien on a dépensé ce mois|DEPENSE_TOTAL",
        "total des charges du mois|DEPENSE_TOTAL",
        "combien la clinique a dépensé en décembre|DEPENSE_TOTAL",
        "montant total des achats ce mois|DEPENSE_TOTAL",
    })
    void trouveLaBonneFonction(String question, String code) {
        List<Trouvee> t = catalogue.chercher(question, admin, 3);
        assertFalse(t.isEmpty(), question);
        assertEquals(code, t.get(0).fonction().code(), () -> question + " → " + t);
    }

    /** Une question par fonction de l'application, formulée autrement que dans le catalogue : toutes doivent être trouvées. */
    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', value = {
        "comment je fais un ticket pour un malade qui arrive|TICKET",
        "comment inscrire un nouveau malade|PATIENT_NOUVEAU",
        "où voir l'historique médical d'un patient|PATIENT_DOSSIER",
        "le patient ne peut pas se connecter à l'application mobile|PATIENT_ACCES",
        "comment modifier le prix d'un motif|MOTIFS",
        "où saisir la tension et la température à l'arrivée|TRIAGE",
        "comment faire payer un patient|CAISSE",
        "le patient veut un duplicata de son reçu|RECU",
        "combien on a encaissé aujourd'hui|CLOTURE",
        "je me suis trompé d'encaissement comment annuler|ANNULER_PAIEMENT",
        "où le médecin saisit le diagnostic|CONSULTER",
        "comment prescrire des médicaments|ORDONNANCE",
        "comment programmer un rendez-vous avec le médecin|RENDEZ_VOUS",
        "le patient demande un arrêt de travail|CERTIFICAT",
        "où imprimer les étiquettes des tubes|LABO_DEMANDE",
        "comment valider les résultats d'analyse|LABO_RESULTATS",
        "donner les résultats d'analyse imprimés au patient|LABO_IMPRESSION",
        "comment ajouter un nouvel examen avec son prix au labo|LABO_CATALOGUE",
        "comment voir les médicaments périmés|PHARMA_STOCK",
        "comment servir une ordonnance à la pharmacie|PHARMA_DELIVRANCE",
        "comment mettre un patient en observation dans un lit|HOSPITALISER",
        "où remplir la feuille de température|SOINS",
        "comment suivre une femme enceinte|MATERNITE_CPN",
        "où noter une naissance|MATERNITE_ACCOUCHEMENT",
        "où enregistrer la contraception|MATERNITE_PF",
        "comment planifier les séances de kiné|KINE",
        "comment faire une prise en charge AMO|ASSURANCES",
        "comment noter un achat de la clinique|DEPENSE_SAISIR",
        "comment approuver une dépense|DEPENSE_VALIDER",
        "où voir le budget des dépenses|DEPENSE_BUDGET",
        "comment ajouter un caissier|PERSONNEL",
        "comment retirer un accès à un rôle|DROITS",
        "où mettre le numéro d'agrément|STRUCTURE",
        "comment renouveler l'abonnement|ABONNEMENT",
        "comment créer un département|DEPARTEMENTS",
        "où voir les statistiques du mois|TABLEAU_DE_BORD",
        "quel est le total dépensé ce mois-ci|DEPENSE_TOTAL",
        "comment publier un créneau|RENDEZ_VOUS",
        "combien de tickets aujourd'hui|TICKET",
    })
    void chaqueFonctionDeLApplicationEstTrouvee(String question, String code) {
        trouveLaBonneFonction(question, code);
    }

    @Test
    void leCatalogueCouvreToutesLesFonctions() {
        assertEquals(39, CatalogueFonctions.FONCTIONS.size());
        assertEquals(39, CatalogueFonctions.FONCTIONS.stream().map(CatalogueFonctions.Fonction::code).distinct().count());
    }

    @Test
    void respecteLesDroits() {
        Trouvee personnel = catalogue.chercher("créer un compte pour le personnel", laborantin, 1).get(0);
        assertEquals("PERSONNEL", personnel.fonction().code());
        assertFalse(personnel.accessible());
        assertTrue(catalogue.chercher("saisir les résultats d'analyse", laborantin, 1).get(0).accessible());
    }

    @Test
    void serviceDesactiveNonAccessible() {
        Contexte sansMaternite = new Contexte(1, "ADMIN", 1, Set.of(), EnumSet.of(ModuleStructure.ACCUEIL));
        assertFalse(catalogue.chercher("enregistrer un accouchement", sansMaternite, 1).get(0).accessible());
    }

    @Test
    void horsSujetSansReponse() {
        assertTrue(catalogue.chercher("quel temps fait-il à Bamako", admin, 3).isEmpty(), () -> catalogue.chercher("quel temps fait-il à Bamako", admin, 3).toString());
    }
}
