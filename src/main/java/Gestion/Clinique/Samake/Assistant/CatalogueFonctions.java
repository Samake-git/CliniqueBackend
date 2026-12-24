package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.Dialogue.Contexte;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Ce que l'application sait faire, écran par écran : l'assistant s'en sert pour répondre à « comment… ? / où… ? »
 * et pour orienter une demande qu'il ne sait pas exécuter lui-même. Chaque fonction porte les mêmes droits que
 * le menu de l'application : on n'indique jamais un écran que la personne ne peut pas ouvrir sans le lui dire.
 *
 * <p>La recherche réutilise l'encodeur de l'assistant (similarité sur des phrases d'exemple) : aucun modèle,
 * quelques dizaines de Ko en mémoire.</p>
 */
@Component
public class CatalogueFonctions {

    /** Une fonction de l'application. {@code permissions} : l'une suffit ; vide = tout le personnel. */
    public record Fonction(String code, String titre, String lien, ModuleStructure module, boolean adminSeul,
                           List<String> permissions, String explication, List<String> exemples) {
        boolean accessible(Contexte u) {
            if (module != null && !u.modulesActifs().contains(module)) return false;
            if (u.admin()) return true;
            if (adminSeul) return false;
            return permissions.isEmpty() || permissions.stream().anyMatch(u.permissions()::contains);
        }
    }

    public record Trouvee(Fonction fonction, double score, boolean accessible) {}

    /** Fonctions que l'assistant sait faire lui-même : « fais-le pour moi » après l'aide lance l'action. */
    static final Map<String, Intention> ACTIONS = Map.of(
        "TICKET", Intention.CREATE_CONSULTATION, "PATIENT_NOUVEAU", Intention.CREATE_PATIENT, "MOTIFS", Intention.CREATE_MOTIF,
        "DEPENSE_SAISIR", Intention.CREATE_DEPENSE, "DEPENSE_VALIDER", Intention.DECIDE_DEPENSE, "PERSONNEL", Intention.CREATE_STAFF,
        "ROLES", Intention.CREATE_STAFF, "RETOURS", Intention.REPORT_FEEDBACK);

    static final double SEUIL = 0.30;

    private static Fonction f(String code, String titre, String lien, ModuleStructure module, String acces, String explication,
                              String... exemples) {
        boolean admin = "ADMIN".equals(acces);
        List<String> permissions = admin || acces.isEmpty() ? List.of() : List.of(acces.split(","));
        return new Fonction(code, titre, lien, module, admin, permissions, explication, List.of(exemples));
    }

    static final List<Fonction> FONCTIONS = List.of(
        // ---------------------------------------------------------------- accueil, patients, caisse
        f("TICKET", "Créer un ticket de consultation", "/tickets", ModuleStructure.ACCUEIL, "ACCUEIL.CREATE",
            "Menu « Accueil et tickets » : cherchez le patient (nom, téléphone ou n° de dossier), choisissez le motif puis enregistrez. "
            + "Je peux aussi le faire pour vous : dites « Crée une consultation pour … ».",
            "créer un ticket", "enregistrer une consultation à l'accueil", "faire passer un patient chez le médecin", "accueil des patients", "un malade arrive", "nouveau ticket", "tickets du jour", "liste des tickets", "file d'attente de l'accueil", "combien de tickets aujourd'hui", "qui attend à l'accueil", "qui est en salle d'attente"),
        f("PATIENT_NOUVEAU", "Enregistrer un nouveau patient", "/patient", null, "PATIENTS.CREATE",
            "Menu « Patients » : bouton d'ajout, puis nom, prénom, sexe, âge ou date de naissance, téléphone et adresse. Un numéro de dossier "
            + "KY-… est attribué automatiquement. Je peux aussi le faire : dites « Enregistre le patient … ».",
            "ajouter un patient", "créer un dossier patient", "inscrire un malade", "nouvelle fiche patient"),
        f("PATIENT_DOSSIER", "Voir le dossier médical d'un patient", "/patient", null, "PATIENTS.READ,DOSSIER.READ",
            "Menu « Patients » : cherchez le patient puis ouvrez son dossier : consultations, analyses, prescriptions, allergies, antécédents.",
            "voir le dossier d'un patient", "historique du patient", "antécédents et allergies", "fiche du malade", "liste des patients", "trouver un patient", "rechercher un patient"),
        f("PATIENT_ACCES", "Donner au patient son accès à l'application mobile", "/patient", null, "PATIENTS.UPDATE,PATIENTS.CREATE",
            "Menu « Patients » : ouvrez la fiche du patient puis « Accès patient » pour imprimer un identifiant et un mot de passe provisoire.",
            "mot de passe du patient", "le patient a oublié son mot de passe", "accès au portail patient", "application mobile du patient"),
        f("MOTIFS", "Gérer les motifs de consultation et leurs prix", "/motifconsultation", ModuleStructure.ACCUEIL, "ACCUEIL.MOTIFS",
            "Menu « Motifs de consultation » : chaque motif a un nom et un prix, utilisés sur les tickets. Je peux en créer un : "
            + "dites « Crée le motif Consultation générale à 5000 FCFA ».",
            "changer le prix d'une consultation", "modifier un motif", "liste des tarifs", "supprimer un motif"),
        f("TRIAGE", "Prendre les constantes à l'accueil (triage)", "/tickets", ModuleStructure.ACCUEIL, "TRIAGE.READ,TRIAGE.CREATE",
            "Menu « Accueil et tickets » : sur le ticket du patient, ouvrez le triage pour saisir tension, température, poids et niveau d'urgence.",
            "prendre la tension", "saisir les constantes", "triage des urgences", "température et poids à l'arrivée"),
        f("CAISSE", "Encaisser un paiement", "/caisse", ModuleStructure.ACCUEIL, "CAISSE.READ",
            "Menu « Caisse (tous les paiements) » : la file d'attente montre tout ce qui reste à payer (tickets, analyses, médicaments, séjours…). "
            + "Choisissez la ligne, le mode de paiement, puis encaissez : le reçu s'imprime.",
            "encaisser", "faire payer le patient", "paiement à la caisse", "le patient veut payer", "file de la caisse", "où se trouve la caisse", "la caisse"),
        f("RECU", "Imprimer ou réimprimer un reçu", "/caisse", ModuleStructure.ACCUEIL, "CAISSE.READ",
            "Menu « Caisse » : onglet du journal, retrouvez le paiement puis ouvrez son reçu pour l'imprimer.",
            "imprimer un reçu", "réimprimer la facture", "reçu de paiement", "duplicata du reçu"),
        f("CLOTURE", "Faire le point de caisse du jour", "/caisse", ModuleStructure.ACCUEIL, "CAISSE.READ",
            "Menu « Caisse » : le journal du jour donne le total encaissé par mode de paiement, par service et par caissier.",
            "point de caisse", "total encaissé aujourd'hui", "clôture de caisse", "combien on a encaissé"),
        f("ANNULER_PAIEMENT", "Annuler un paiement", "/caisse", ModuleStructure.ACCUEIL, "CAISSE.UPDATE,CAISSE.DELETE",
            "Menu « Caisse » : ouvrez le reçu concerné puis annulez-le en indiquant le motif. L'annulation reste tracée.",
            "annuler un reçu", "erreur d'encaissement", "rembourser un patient", "annuler un paiement", "je me suis trompé à la caisse"),
        // ---------------------------------------------------------------- soins médicaux
        f("CONSULTER", "Faire la consultation (médecin)", "/consultation", ModuleStructure.CONSULTATIONS, "CONSULTATIONS.READ",
            "Menu « Consultations » : ouvrez le patient en attente, saisissez l'examen, le diagnostic (CIM-10), puis prescrivez "
            + "médicaments, analyses ou hospitalisation depuis la consultation.",
            "consulter un patient", "saisir le diagnostic", "patients en attente du médecin", "faire la consultation", "patients du jour du docteur", "le médecin voit ses patients", "salle d'attente du médecin"),
        f("ORDONNANCE", "Faire une ordonnance", "/prescription", ModuleStructure.CONSULTATIONS, "PRESCRIPTIONS.READ,PRESCRIPTIONS.CREATE",
            "Depuis la consultation, ajoutez les médicaments (dose, durée) ; l'ordonnance s'imprime et part à la pharmacie. "
            + "Le menu « Prescriptions » liste toutes les ordonnances.",
            "prescrire des médicaments", "imprimer une ordonnance", "ordonnance", "liste des prescriptions"),
        f("RENDEZ_VOUS", "Prendre un rendez-vous", "/emplois", ModuleStructure.RENDEZ_VOUS, "RENDEZ_VOUS.READ",
            "Menu « Rendez-vous et planning » : dans la journée du médecin, touchez une heure « Libre », puis choisissez le patient. "
            + "L'onglet « À confirmer » montre les demandes faites par les patients ; « Publier des heures » ouvre le planning d'un médecin.",
            "prendre un rendez-vous", "planning des médecins", "programmer une visite", "agenda", "rendez vous pour demain", "programmer un rendez-vous", "rendez-vous de contrôle", "revoir le patient dans une semaine", "donner une date au patient",
            "publier un créneau", "publier des heures de consultation", "créneaux du médecin", "ouvrir des plages horaires"),
        f("CERTIFICAT", "Faire un certificat médical ou une lettre", "/consultation", ModuleStructure.CONSULTATIONS, "CONSULTATIONS.CREATE",
            "Dans « Consultations », bouton « Certificat » sur la ligne du patient : certificat médical, repos, aptitude, attestation de présence "
            + "ou lettre de référence. Le médecin relit le texte, signe et imprime.",
            "certificat médical", "arrêt de travail", "repos médical", "attestation de présence", "lettre de référence", "certificat d'aptitude"),
        // ---------------------------------------------------------------- laboratoire
        f("LABO_DEMANDE", "Suivre les demandes d'analyses", "/laboratoire", ModuleStructure.LABORATOIRE, "LABORATOIRE.READ",
            "Menu « Laboratoire » : 1 prélèvement et étiquettes, 2 réception des échantillons, 3 saisie des résultats, 4 validation, 5 impression.",
            "demande d'analyse", "prélèvement", "étiquettes des tubes", "réception des échantillons", "laboratoire", "analyses en attente", "examens demandés par le médecin"),
        f("LABO_RESULTATS", "Saisir et valider les résultats d'analyse", "/laboratoire", ModuleStructure.LABORATOIRE, "LABORATOIRE.READ",
            "Menu « Laboratoire » › « Saisie des résultats » puis « Validation biologique » (biologiste). Les valeurs critiques sont signalées.",
            "saisir les résultats", "valider une analyse", "résultat de laboratoire", "valeurs critiques", "résultats de la goutte épaisse", "NFS glycémie TDR widal ECBU", "mettre les résultats du bilan", "résultat du test de paludisme"),
        f("LABO_IMPRESSION", "Imprimer un compte rendu d'analyses", "/laboratoire/comptes-rendus", ModuleStructure.LABORATOIRE,
            "LABORATOIRE.READ",
            "Menu « Laboratoire » › « Impression des résultats » : choisissez le patient et imprimez le compte rendu validé.",
            "imprimer les résultats", "compte rendu d'analyse", "donner les résultats au patient"),
        f("LABO_CATALOGUE", "Paramétrer les analyses (types, prix, valeurs normales)", "/typeAnalyse", ModuleStructure.LABORATOIRE,
            "LABORATOIRE.READ",
            "Menu « Laboratoire » › Paramétrage : types d'analyse et leurs prix, catégories, valeurs de référence et catalogue.",
            "ajouter un type d'analyse", "prix des analyses", "valeurs de référence", "catalogue des examens", "nouvel examen au laboratoire", "prix d'un examen", "modifier le prix d'une analyse", "changer le prix d'un examen de laboratoire"),
        // ---------------------------------------------------------------- pharmacie
        f("PHARMA_STOCK", "Gérer le stock de médicaments", "/pharmacie", ModuleStructure.PHARMACIE, "PHARMACIE.READ",
            "Menu « Pharmacie et stock » : entrées de lots (quantité, péremption, prix), alertes de rupture et de péremption, inventaire.",
            "ajouter un médicament au stock", "entrée de stock", "médicaments périmés", "rupture de stock", "inventaire pharmacie"),
        f("PHARMA_DELIVRANCE", "Délivrer une ordonnance", "/pharmacie", ModuleStructure.PHARMACIE, "PHARMACIE.READ",
            "Menu « Pharmacie et stock » : ouvrez l'ordonnance à délivrer, servez les lots proposés ; le paiement se fait à la caisse.",
            "délivrer les médicaments", "servir une ordonnance", "vente de médicaments", "pharmacie"),
        // ---------------------------------------------------------------- hospitalisation, soins
        f("HOSPITALISER", "Hospitaliser un patient (admission, lit)", "/hospitalisation", ModuleStructure.HOSPITALISATION,
            "HOSPITALISATION.READ",
            "Menu « Hospitalisation et lits » : admettez le patient, choisissez service, chambre et lit ; la sortie calcule le séjour à payer.",
            "hospitaliser", "admission", "mettre un patient en observation", "lits disponibles", "sortie d'hospitalisation", "lits libres", "chambres libres"),
        f("SOINS", "Plan de soins et administrations infirmières", "/soins", ModuleStructure.SOINS, "SOINS.READ",
            "Menu « Soins infirmiers » : pour chaque patient hospitalisé, le plan de soins, les administrations à cocher, "
            + "les constantes (feuille de température) et les transmissions.",
            "soins infirmiers", "feuille de température", "administrer un traitement", "transmissions de l'équipe", "noter la température d'un malade", "relever les constantes", "température du malade"),
        // ---------------------------------------------------------------- maternité, kiné
        f("MATERNITE_CPN", "Suivre une grossesse (CPN)", "/maternite", ModuleStructure.MATERNITE, "MATERNITE.READ",
            "Menu « Maternité » : ouvrez une grossesse (1re CPN), puis les visites prénatales, bilans et alertes.",
            "consultation prénatale", "ouvrir une grossesse", "CPN", "suivi de grossesse", "femme enceinte"),
        f("MATERNITE_ACCOUCHEMENT", "Enregistrer un accouchement", "/maternite", ModuleStructure.MATERNITE, "MATERNITE.READ",
            "Menu « Maternité » › « Terme proche · salle de naissance » : partogramme, accouchement, nouveau-né puis suites de couches.",
            "enregistrer un accouchement", "naissance", "partogramme", "nouveau-né", "suites de couches"),
        f("MATERNITE_PF", "Planification familiale", "/maternite?onglet=pf", ModuleStructure.MATERNITE, "MATERNITE.READ",
            "Menu « Maternité » › « Planification familiale » : méthode choisie et prochains rendez-vous.",
            "planning familial", "contraception", "planification familiale"),
        f("KINE", "Rééducation et kinésithérapie", "/reeducation", ModuleStructure.REEDUCATION, "REEDUCATION.READ",
            "Menu « Kinésithérapie » : prescriptions à accueillir, programmes, séances du jour, bilans et paiements des séances.",
            "kinésithérapie", "séance de rééducation", "programme de kiné", "bilan kiné", "kiné", "séances de kiné", "kine"),
        f("ASSURANCES", "Assurances et tiers payant", "/assurances", ModuleStructure.ASSURANCES, "ASSURANCES.READ",
            "Menu « Assurances et tiers payant » : organismes, conventions et taux, prises en charge des patients et bordereaux à envoyer.",
            "assurance", "AMO", "tiers payant", "prise en charge", "bordereau pour l'assurance"),
        // ---------------------------------------------------------------- dépenses
        f("DEPENSE_SAISIR", "Saisir une dépense", "/depenses?action=nouvelle", null, "DEPENSES.CREATE",
            "Menu « Dépenses » › « Saisir une dépense » : catégorie, montant, fournisseur et pièce justificative. Au-dessus du seuil, "
            + "elle attend la validation de la direction, puis le paiement. Je peux aussi la saisir pour vous : dites « Dépense de 25 000 F "
            + "pour le gasoil du groupe ».",
            "saisir une dépense", "enregistrer un achat", "dépense de la clinique", "noter une sortie d'argent", "noter un achat", "acheter du matériel"),
        f("DEPENSE_VALIDER", "Valider ou payer une dépense", "/depenses?onglet=valider", null, "DEPENSES.VALIDER,DEPENSES.PAYER",
            "Menu « Dépenses » › « Dépenses à valider » (direction) puis « Dépenses à payer » (caisse ou comptable). "
            + "Je peux aussi le faire : dites « Valide la dépense DEP-… » ou « Paye la dépense DEP-… en espèces ».",
            "valider une dépense", "payer une dépense", "dépenses en attente", "approuver un achat"),
        f("DEPENSE_TOTAL", "Combien la structure a dépensé", "/depenses", null, "DEPENSES.READ",
            "Menu « Dépenses » › « Tableau de bord et budget » : ce qui a été dépensé ce mois, par catégorie, face au budget et aux recettes.",
            "combien on a dépensé ce mois", "où voir combien on a dépensé", "total des dépenses du mois", "total des charges du mois",
            "montant des dépenses", "dépenses de ce mois", "combien la clinique a dépensé", "combien d'argent est sorti ce mois", "bénéfice de la clinique", "recettes et dépenses"),
        f("DEPENSE_BUDGET", "Budget, fournisseurs et charges mensuelles", "/depenses?onglet=categories", null, "DEPENSES.READ",
            "Menu « Dépenses » › « Catégories et budgets » : budgets par catégorie, fournisseurs et charges qui reviennent chaque mois.",
            "budget", "budget des dépenses", "fournisseurs", "ajouter un fournisseur", "loyer et salaires chaque mois"),
        // ---------------------------------------------------------------- administration
        f("PERSONNEL", "Créer un compte pour un membre du personnel", "/utilisateurs", null, "ADMIN",
            "Menu « Comptes du personnel » : ajoutez la personne avec son rôle (médecin, caissier, laborantin…). Chacun doit avoir son compte. "
            + "Je peux aussi le créer pour vous : dites « crée un compte caissière pour Awa Traoré, 76 12 34 56 ».",
            "réinitialiser le mot de passe d'un agent", "compte bloqué d'un employé", "créer un compte pour le personnel", "ajouter un médecin", "nouvel utilisateur", "compte caissier", "ajouter un infirmier", "ajouter un caissier", "ajouter une caissière", "créer un compte pour un employé", "nouveau membre du personnel"),
        f("ROLES", "Les rôles du personnel et ce que chacun peut faire", "/droits-acces", null, "ADMIN",
            ParcoursPersonnel.ROLES.stream().map(r -> r.libelle() + " : " + r.description()).collect(java.util.stream.Collectors.joining(" ; ", "", "."))
                + " Les droits de chaque rôle se modifient dans « Droits d'accès ».",
            "quels rôles existent", "que peut faire un caissier", "un caissier peut voir quoi", "les rôles caissier et comptable", "différence entre réceptionniste et caissier", "quel rôle donner",
            "rôle d'une sage-femme", "à quoi sert le rôle comptable", "liste des rôles"),
        f("DROITS", "Donner ou retirer des droits", "/droits-acces", null, "ADMIN",
            "Menu « Droits d'accès » : cochez pour chaque rôle ce qu'il peut consulter, créer, modifier, valider ou payer.",
            "donner des droits", "permissions", "retirer un accès", "qui peut voir quoi", "modifier les droits d'un rôle", "droits du médecin, du caissier ou du laborantin", "autoriser un rôle à voir un écran"),
        f("STRUCTURE", "Paramètres de la structure (nom, logo, agrément)", "/structure", null, "ADMIN",
            "Menu « Paramètres de la structure » : nom, adresse, téléphone, n° d'agrément, logo et cachet, et les services activés.",
            "changer le logo", "adresse de la clinique", "numéro d'agrément", "activer un service", "paramètres", "activer la maternité", "activer le laboratoire", "ajouter un service à la structure", "cachet et tampon de la clinique", "en-tête des documents imprimés", "signature sur les reçus"),
        f("ABONNEMENT", "Mon abonnement et ses factures", "/abonnement", null, "ADMIN",
            "Menu « Mon abonnement » : formule, date de fin, factures et reçus de l'abonnement.",
            "abonnement", "payer l'abonnement", "facture de l'abonnement", "renouveler"),
        f("DEPARTEMENTS", "Départements de la structure", "/departement", null, "ADMIN",
            "Menu « Départements » : créez les départements ou services auxquels rattacher le personnel.",
            "créer un département", "services de la clinique"),
        f("RETOURS", "Signaler un problème ou proposer une amélioration à Keneyaso", "/retours", null, "",
            "Menu « Signaler un problème ou une idée » : choisissez problème, amélioration ou question, la partie concernée, puis décrivez. "
            + "L'équipe Keneyaso répond et vous suivez la réponse au même endroit. Je peux aussi l'envoyer pour vous : dites « signale que… ».",
            "signaler un problème", "proposer une amélioration", "envoyer une suggestion", "bug de l'application", "réclamation",
            "contacter Keneyaso", "support technique", "l'application ne marche pas", "suivre ma réclamation"),
        f("TABLEAU_DE_BORD", "Tableau de bord et statistiques", "/dashboard", null, "",
            "Menu « Tableau de bord » : l'activité du jour et du mois selon vos droits (patients, recettes, consultations…).",
            "statistiques", "chiffres du mois", "activité de la clinique", "rapport", "tableau de bord", "recettes du mois", "chiffre d'affaires", "combien de patients ce mois"));

    private final EncodeurTexte encodeur = new EncodeurHache();
    /** Mot distinctif (présent dans une ou deux fonctions seulement) → ces fonctions : « lit » désigne l'hospitalisation. */
    private final Map<String, Set<Integer>> distinctifs = new HashMap<>();
    static final double BONUS_DISTINCTIF = 0.14, BONUS_DISTINCTIF_MAX = 0.28;
    /** Mots de question ou de verbe passe-partout : jamais distinctifs, même s'ils n'apparaissent que dans une fonction. */
    private static final Set<String> GENERIQUES = Set.of("quel", "quell", "comment", "fait", "fair", "faire", "voir", "combien", "temp",
        "chaque", "chacun", "quoi", "donn", "donner", "existe", "exist", "sert", "liste");
    private final List<List<Map<Integer, Float>>> vecteurs = new ArrayList<>();

    public CatalogueFonctions() {
        List<String> corpus = new ArrayList<>();
        FONCTIONS.forEach(f -> { corpus.add(f.titre()); corpus.addAll(f.exemples()); corpus.add(f.explication()); });
        encodeur.apprendre(corpus);
        for (Fonction f : FONCTIONS) {
            List<Map<Integer, Float>> v = new ArrayList<>();
            v.add(encodeur.encoder(f.titre()));
            f.exemples().forEach(e -> v.add(encodeur.encoder(e)));
            v.add(encodeur.encoder(f.explication()));
            vecteurs.add(v);
        }
        Map<String, Set<Integer>> index = new HashMap<>();
        for (int i = 0; i < FONCTIONS.size(); i++) {
            Fonction f = FONCTIONS.get(i);
            List<String> textes = new ArrayList<>(f.exemples());
            textes.add(f.titre());
            for (String t : textes) for (String m : TexteNormalise.mots(t)) index.computeIfAbsent(cle(m), k -> new HashSet<>()).add(i);
        }
        index.forEach((mot, fonctions) -> { if (fonctions.size() <= 2 && mot.length() >= 3 && !GENERIQUES.contains(mot)) distinctifs.put(mot, fonctions); });
    }

    /** Les fonctions les plus proches de la demande, au-dessus du seuil, triées. */
    /** Racine sans pluriel : « lits » et « lit » se rejoignent. */
    private static String cle(String racine) {
        return racine.length() > 3 && (racine.endsWith("s") || racine.endsWith("x")) ? racine.substring(0, racine.length() - 1) : racine;
    }

    public List<Trouvee> chercher(String texte, Contexte u, int max) {
        Map<Integer, Float> v = encodeur.encoder(texte);
        double[] bonus = new double[FONCTIONS.size()];
        for (String m : new LinkedHashSet<>(TexteNormalise.mots(texte))) {
            Set<Integer> fonctions = distinctifs.get(cle(m));
            if (fonctions != null) for (int i : fonctions) bonus[i] += BONUS_DISTINCTIF / fonctions.size();
        }
        List<Trouvee> trouvees = new ArrayList<>();
        for (int i = 0; i < FONCTIONS.size(); i++) {
            double base = vecteurs.get(i).stream().mapToDouble(e -> EncodeurTexte.cosinus(v, e)).max().orElse(0);
            // Le mot distinctif départage des fonctions proches ; il ne suffit pas seul (« quel temps fait-il » n'est pas une fonction).
            double score = base + (base >= 0.12 ? Math.min(BONUS_DISTINCTIF_MAX, bonus[i]) : 0);
            if (score >= SEUIL) trouvees.add(new Trouvee(FONCTIONS.get(i), Math.round(score * 1000) / 1000.0, FONCTIONS.get(i).accessible(u)));
        }
        trouvees.sort(Comparator.comparingDouble(Trouvee::score).reversed());
        return trouvees.subList(0, Math.min(max, trouvees.size()));
    }
}
