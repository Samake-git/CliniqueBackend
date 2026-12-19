package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.EntityExtractor.Reponse;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Audit de conformité par règles pondérées. Deux sources, jamais mélangées :
 * <ul>
 *   <li>{@link Source#VERIFIEE} : évaluée sur les données de la base ({@link DonneesAudit}), avec la preuve chiffrée ;</li>
 *   <li>{@link Source#DECLAREE} : réponse oui / non de l'utilisateur, affichée comme telle.</li>
 * </ul>
 * Sans donnée ni réponse, une règle reste {@link Resultat#NON_EVALUE} : elle ne compte ni pour ni contre le score
 * et la couverture de l'audit l'indique. Le moteur n'invente aucun fait et ne cite aucune réglementation précise.
 */
@Component
public class ClinicAuditEngine {

    public enum Source { VERIFIEE, DECLAREE }

    public enum Resultat { CONFORME, ECART, NON_EVALUE }

    record Evaluation(Resultat resultat, String preuve) {
        static Evaluation ok(String preuve) { return new Evaluation(Resultat.CONFORME, preuve); }
        static Evaluation ecart(String preuve) { return new Evaluation(Resultat.ECART, preuve); }
        static Evaluation inconnu(String preuve) { return new Evaluation(Resultat.NON_EVALUE, preuve); }
    }

    record Regle(String code, String domaine, String libelle, int poids, boolean critique, Source source, String action, String lien,
                 Predicate<DonneesAudit> applicable, Function<DonneesAudit, Evaluation> evaluation, String question) {}

    public record Constat(String code, String domaine, String libelle, int poids, boolean critique, Source source,
                          Resultat resultat, String preuve, String action, String lien) {}

    public record Question(String code, String domaine, String texte, boolean critique) {}

    public record Diagnostic(Integer score, String niveau, int couverture, int conformes, int ecarts, int nonEvalues,
                             List<Constat> constats, List<Constat> actionsPrioritaires, List<String> pointsForts,
                             Instant genereLe, String avertissement) {}

    public record Etape(String libelle, String etat, String action, String lien) {}

    public record Phase(String titre, List<Etape> etapes) {}

    public record Guide(int progression, Etape prochaineEtape, List<Phase> phases, String avertissement) {}

    private static final Predicate<DonneesAudit> TOUJOURS = d -> true;

    static final List<Regle> REGLES = List.of(
        // --- Identité et autorisation (données vérifiées) ---
        new Regle("PROFIL", "Identité et autorisation", "Coordonnées de la structure complètes", 2, false, Source.VERIFIEE,
            "Renseignez le nom, l'adresse et le téléphone dans la fiche de la structure.", "/structure", TOUJOURS,
            d -> {
                List<String> manque = new ArrayList<>();
                if (!d.nomRenseigne()) manque.add("nom");
                if (!d.adresseRenseignee()) manque.add("adresse");
                if (!d.telephoneRenseigne()) manque.add("téléphone");
                return manque.isEmpty() ? Evaluation.ok("Nom, adresse et téléphone renseignés.")
                    : Evaluation.ecart("Manquant : " + String.join(", ", manque) + ".");
            }, null),
        new Regle("AGREMENT", "Identité et autorisation", "Numéro d'agrément ou d'autorisation enregistré", 3, true, Source.VERIFIEE,
            "Saisissez le numéro d'autorisation d'ouverture dans la fiche de la structure (l'outil ne vérifie pas sa validité auprès des autorités).",
            "/structure", TOUJOURS,
            d -> d.agrementRenseigne() ? Evaluation.ok("Un numéro est enregistré (validité non contrôlée par l'outil).")
                : Evaluation.ecart("Aucun numéro d'agrément enregistré."), null),
        new Regle("IDENTITE_VISUELLE", "Identité et autorisation", "Logo et cachet pour les documents officiels", 1, false, Source.VERIFIEE,
            "Ajoutez le logo et le cachet : ils figurent sur les reçus, bons et comptes rendus.", "/structure", TOUJOURS,
            d -> d.logoPresent() && d.cachetPresent() ? Evaluation.ok("Logo et cachet présents.")
                : Evaluation.ecart((d.logoPresent() ? "" : "Logo absent. ") + (d.cachetPresent() ? "" : "Cachet absent.")), null),
        new Regle("ABONNEMENT", "Identité et autorisation", "Abonnement actif", 3, true, Source.VERIFIEE,
            "Renouvelez l'abonnement pour garder l'accès aux modules.", "/abonnement", TOUJOURS,
            d -> d.abonnementActif()
                ? Evaluation.ok(d.abonnementJusquau() == null ? "Abonnement actif." : "Actif jusqu'au " + d.abonnementJusquau() + ".")
                : Evaluation.ecart("Abonnement expiré ou suspendu."), null),
        // --- Équipe et droits ---
        new Regle("EQUIPE", "Équipe et droits", "Chaque membre du personnel a son propre compte", 2, false, Source.VERIFIEE,
            "Créez un compte par personne : chaque action est ainsi tracée à son auteur.", "/utilisateurs", TOUJOURS,
            d -> d.comptesPersonnelActifs() >= 2 ? Evaluation.ok(d.comptesPersonnelActifs() + " comptes du personnel actifs.")
                : Evaluation.ecart("Seulement " + d.comptesPersonnelActifs() + " compte actif : tout le monde partage-t-il le même ?"), null),
        new Regle("SEPARATION_CAISSE", "Équipe et droits", "La caisse est tenue par un caissier distinct de la direction", 2, false,
            Source.VERIFIEE, "Créez un compte « Caissier » : celui qui encaisse ne doit pas être celui qui valide les dépenses.", "/utilisateurs",
            d -> d.module(ModuleStructure.ACCUEIL),
            d -> d.role("CAISSIER") > 0 ? Evaluation.ok(d.role("CAISSIER") + " compte(s) caissier.")
                : Evaluation.ecart("Aucun compte caissier : la direction encaisse elle-même."), null),
        new Regle("SOIGNANTS_ORDRE", "Équipe et droits", "Médecins enregistrés avec leur numéro d'inscription à l'Ordre", 2, false,
            Source.VERIFIEE, "Complétez le numéro d'Ordre de chaque médecin (il figure sur les ordonnances).", "/utilisateurs",
            d -> d.module(ModuleStructure.CONSULTATIONS),
            d -> d.medecins() == 0 ? Evaluation.ecart("Aucun compte médecin alors que le module Consultations est actif.")
                : d.medecinsSansNumeroOrdre() == 0 ? Evaluation.ok(d.medecins() + " médecin(s), tous avec un numéro d'Ordre.")
                : Evaluation.ecart(d.medecinsSansNumeroOrdre() + " médecin(s) sur " + d.medecins() + " sans numéro d'Ordre."), null),
        // --- Activité ---
        new Regle("TARIFS", "Activité et tarifs", "Tarifs de consultation définis", 2, false, Source.VERIFIEE,
            "Définissez les motifs de consultation et leur prix : la caisse facture à partir d'eux.", "/motifconsultation",
            d -> d.module(ModuleStructure.ACCUEIL),
            d -> d.tarifsConsultation() == 0 ? Evaluation.ecart("Aucun motif de consultation.")
                : d.tarifsGratuits() == d.tarifsConsultation() ? Evaluation.ecart("Tous les motifs sont à 0 FCFA.")
                : Evaluation.ok(d.tarifsConsultation() + " motif(s) dont " + (d.tarifsConsultation() - d.tarifsGratuits()) + " payant(s)."), null),
        new Regle("DOSSIERS", "Activité et tarifs", "Chaque patient a un numéro de dossier", 1, false, Source.VERIFIEE,
            "Ouvrez la fiche des patients anciens pour leur attribuer un numéro de dossier.", "/patient", TOUJOURS,
            d -> d.patients() == 0 ? Evaluation.inconnu("Aucun patient enregistré pour l'instant.")
                : d.patientsSansDossier() == 0 ? Evaluation.ok("Les " + d.patients() + " patients ont un numéro de dossier.")
                : Evaluation.ecart(d.patientsSansDossier() + " patient(s) sur " + d.patients() + " sans numéro de dossier."), null),
        // --- Argent ---
        new Regle("SEUIL_DEPENSES", "Caisse et dépenses", "Seuil de validation des dépenses fixé", 1, false, Source.VERIFIEE,
            "Fixez le montant au-delà duquel une dépense doit être validée par la direction.", "/depenses?onglet=categories", TOUJOURS,
            d -> d.seuilValidationDepenses() == null ? Evaluation.inconnu("Paramètres des dépenses jamais ouverts.")
                : d.seuilValidationDepenses() > 0 ? Evaluation.ok("Seuil fixé à " + d.seuilValidationDepenses() + " FCFA.")
                : Evaluation.ecart("Seuil à 0 : toutes les dépenses attendent la direction, même les plus petites."), null),
        new Regle("BUDGETS", "Caisse et dépenses", "Budgets mensuels définis", 1, false, Source.VERIFIEE,
            "Donnez un budget mensuel aux principales catégories de dépenses pour être alerté des dépassements.",
            "/depenses?onglet=categories", TOUJOURS,
            d -> d.categoriesAvecBudget() > 0 ? Evaluation.ok(d.categoriesAvecBudget() + " catégorie(s) avec un budget.")
                : Evaluation.ecart("Aucun budget défini."), null),
        new Regle("JUSTIFICATIFS", "Caisse et dépenses", "Dépenses payées justifiées par une pièce", 2, false, Source.VERIFIEE,
            "Joignez la facture ou le reçu à chaque dépense payée.", "/depenses?onglet=liste", TOUJOURS,
            d -> {
                if (d.depensesPayees90j() == 0) return Evaluation.inconnu("Aucune dépense payée ces 90 derniers jours.");
                long avec = d.depensesPayees90j() - d.depensesPayeesSansPiece90j();
                long pourcentage = Math.round(100.0 * avec / d.depensesPayees90j());
                String preuve = avec + " sur " + d.depensesPayees90j() + " dépenses payées en 90 jours ont une pièce (" + pourcentage + " %).";
                return pourcentage >= 90 ? Evaluation.ok(preuve) : Evaluation.ecart(preuve);
            }, null),
        new Regle("DEPENSES_EN_ATTENTE", "Caisse et dépenses", "Aucune dépense en attente de validation depuis plus de 7 jours", 1, false,
            Source.VERIFIEE, "Validez ou rejetez les dépenses en attente.", "/depenses?onglet=valider", TOUJOURS,
            d -> d.depensesEnAttentePlusDe7j() == 0 ? Evaluation.ok("Aucune dépense en attente ancienne.")
                : Evaluation.ecart(d.depensesEnAttentePlusDe7j() + " dépense(s) en attente depuis plus de 7 jours."), null),
        // --- Qualité et sécurité des soins (déclaratif) ---
        new Regle("DECHETS", "Qualité et sécurité des soins", "Déchets de soins triés et éliminés par une filière identifiée", 3, true,
            Source.DECLAREE, "Mettez en place des boîtes pour objets piquants et des poubelles dédiées, et notez qui les enlève.", null, TOUJOURS,
            null, "Les déchets de soins (aiguilles, pansements souillés) sont-ils triés dans des contenants dédiés puis enlevés par une filière connue ?"),
        new Regle("STERILISATION", "Qualité et sécurité des soins", "Matériel réutilisable stérilisé selon une procédure écrite", 3, true,
            Source.DECLAREE, "Rédigez et affichez la procédure de nettoyage et de stérilisation du matériel.", null,
            d -> !"PHARMACIE".equalsIgnoreCase(d.typeStructure()),
            null, "Le matériel médical réutilisable est-il stérilisé selon une procédure écrite et connue de l'équipe ?"),
        new Regle("HYGIENE_MAINS", "Qualité et sécurité des soins", "Hygiène des mains possible dans chaque salle de soins", 2, false,
            Source.DECLAREE, "Installez un point d'eau avec savon ou du gel hydroalcoolique dans chaque salle.", null, TOUJOURS,
            null, "Chaque salle de soins a-t-elle un point d'eau avec savon ou du gel hydroalcoolique ?"),
        new Regle("URGENCE", "Qualité et sécurité des soins", "Matériel d'urgence disponible et vérifié", 2, false, Source.DECLAREE,
            "Préparez une trousse ou un chariot d'urgence et vérifiez-le chaque mois.", null,
            d -> !"PHARMACIE".equalsIgnoreCase(d.typeStructure()),
            null, "Une trousse ou un chariot d'urgence est-il disponible et vérifié régulièrement ?"),
        new Regle("FROID", "Qualité et sécurité des soins", "Produits sensibles conservés au froid avec relevé de température", 2, false,
            Source.DECLAREE, "Tenez un relevé quotidien de la température du réfrigérateur.", null,
            d -> d.module(ModuleStructure.PHARMACIE) || d.module(ModuleStructure.LABORATOIRE) || d.module(ModuleStructure.MATERNITE),
            null, "Les médicaments, vaccins ou réactifs sensibles sont-ils au réfrigérateur avec un relevé de température ?"),
        new Regle("INCENDIE", "Qualité et sécurité des soins", "Extincteurs vérifiés depuis moins d'un an", 1, false, Source.DECLAREE,
            "Faites vérifier les extincteurs et notez la date sur chacun.", null, TOUJOURS,
            null, "Les extincteurs ont-ils été vérifiés il y a moins d'un an ?"),
        new Regle("CONFIDENTIALITE", "Qualité et sécurité des soins", "Dossiers papier rangés sous clé", 1, false, Source.DECLAREE,
            "Rangez les dossiers papier dans une armoire fermée à clé.", null, TOUJOURS,
            null, "Les dossiers papier des patients sont-ils rangés sous clé ?"));

    private static final List<String> PHASES = List.of("Identité et autorisation", "Équipe et droits", "Activité et tarifs",
        "Caisse et dépenses", "Qualité et sécurité des soins");

    private static final String AVERTISSEMENT = "Score calculé uniquement sur les points évalués. Les points « vérifiés » viennent des "
        + "données de la plateforme ; les points « déclarés » reposent sur vos réponses. Cet audit ne remplace pas une inspection officielle.";

    /** Questions déclaratives applicables à cette structure, dans l'ordre. */
    public List<Question> questions(DonneesAudit d) {
        return REGLES.stream().filter(r -> r.source() == Source.DECLAREE && r.applicable().test(d))
            .map(r -> new Question(r.code(), r.domaine(), r.question(), r.critique())).toList();
    }

    public Diagnostic evaluer(DonneesAudit d, Map<String, Reponse> declarations) {
        Map<String, Reponse> reponses = declarations == null ? Map.of() : declarations;
        List<Constat> constats = new ArrayList<>();
        for (Regle r : REGLES) {
            if (!r.applicable().test(d)) continue;
            Evaluation e = r.source() == Source.VERIFIEE ? r.evaluation().apply(d) : declaree(reponses.get(r.code()));
            constats.add(new Constat(r.code(), r.domaine(), r.libelle(), r.poids(), r.critique(), r.source(), e.resultat(), e.preuve(),
                r.action(), r.lien()));
        }
        int poidsEvalues = 0, poidsConformes = 0, poidsTotal = 0;
        for (Constat c : constats) {
            poidsTotal += c.poids();
            if (c.resultat() == Resultat.NON_EVALUE) continue;
            poidsEvalues += c.poids();
            if (c.resultat() == Resultat.CONFORME) poidsConformes += c.poids();
        }
        Integer score = poidsEvalues == 0 ? null : (int) Math.round(100.0 * poidsConformes / poidsEvalues);
        boolean ecartCritique = constats.stream().anyMatch(c -> c.critique() && c.resultat() == Resultat.ECART);
        String niveau = score == null ? "Non évaluable" : score >= 85 && !ecartCritique ? "Bon" : score >= 60 ? "À améliorer" : "Insuffisant";
        List<Constat> priorites = constats.stream().filter(c -> c.resultat() == Resultat.ECART)
            .sorted(Comparator.comparing(Constat::critique).reversed().thenComparing(Comparator.comparingInt(Constat::poids).reversed()))
            .limit(5).toList();
        List<String> forts = constats.stream().filter(c -> c.resultat() == Resultat.CONFORME && c.poids() >= 2)
            .map(Constat::libelle).toList();
        return new Diagnostic(score, niveau, poidsTotal == 0 ? 0 : (int) Math.round(100.0 * poidsEvalues / poidsTotal),
            compter(constats, Resultat.CONFORME), compter(constats, Resultat.ECART), compter(constats, Resultat.NON_EVALUE),
            constats, priorites, forts, Instant.now(), AVERTISSEMENT);
    }

    /** Guide du promoteur : les étapes de mise en place, dans l'ordre, établies sur les seules données vérifiées. */
    public Guide guide(DonneesAudit d) {
        Map<String, List<Etape>> parPhase = new LinkedHashMap<>();
        PHASES.forEach(p -> parPhase.put(p, new ArrayList<>()));
        int faites = 0, total = 0;
        Etape prochaine = null;
        for (Constat c : evaluer(d, Map.of()).constats()) {
            if (c.source() != Source.VERIFIEE) continue;
            String etat = switch (c.resultat()) { case CONFORME -> "FAIT"; case ECART -> "A_FAIRE"; case NON_EVALUE -> "PLUS_TARD"; };
            Etape etape = new Etape(c.libelle(), etat, c.resultat() == Resultat.CONFORME ? c.preuve() : c.action(), c.lien());
            parPhase.get(c.domaine()).add(etape);
            if (c.resultat() != Resultat.NON_EVALUE) total++;
            if (c.resultat() == Resultat.CONFORME) faites++;
            if (prochaine == null && c.resultat() == Resultat.ECART) prochaine = etape;
        }
        Etape qualite = new Etape("Répondre au questionnaire qualité et sécurité des soins", "A_FAIRE",
            "Dites « faire l'audit de la clinique » : l'assistant vous pose " + questions(d).size() + " questions.", "/assistant");
        parPhase.get("Qualité et sécurité des soins").add(qualite);
        total++;
        if (prochaine == null) prochaine = qualite;
        List<Phase> phases = parPhase.entrySet().stream().filter(e -> !e.getValue().isEmpty())
            .map(e -> new Phase(e.getKey(), List.copyOf(e.getValue()))).toList();
        return new Guide(total == 0 ? 0 : (int) Math.round(100.0 * faites / total), prochaine, phases,
            "Étapes établies à partir des données de la plateforme. Les démarches administratives (autorisation, inscriptions) "
                + "se vérifient auprès des autorités sanitaires compétentes.");
    }

    private static Evaluation declaree(Reponse r) {
        if (r == null || r == Reponse.NE_SAIT_PAS) return Evaluation.inconnu(r == null ? "Question non posée ou sans réponse." : "Réponse : je ne sais pas.");
        return r == Reponse.OUI ? Evaluation.ok("Déclaré : oui.") : Evaluation.ecart("Déclaré : non.");
    }

    private static int compter(List<Constat> constats, Resultat r) {
        return (int) constats.stream().filter(c -> c.resultat() == r).count();
    }
}
