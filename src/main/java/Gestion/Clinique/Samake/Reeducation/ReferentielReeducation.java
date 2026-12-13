package Gestion.Clinique.Samake.Reeducation;

import java.util.*;

/**
 * Référentiels de la rééducation, communs à toutes les structures :
 * <ul>
 *   <li>catégories de la CIF (Classification internationale du fonctionnement, du handicap et de la santé, OMS 2001),
 *       avec l'« ensemble réadaptation » de 30 catégories recommandé par l'OMS pour décrire le fonctionnement en rééducation ;</li>
 *   <li>échelles et mesures validées : douleur (EVA), goniométrie, testing musculaire MRC, indice de Barthel, Timed Up and Go,
 *       test de marche de 6 minutes, échelle de Berg, Rankin modifié, GMFCS, Borg, distance doigts-sol.</li>
 * </ul>
 * Chaque mesure dit dans quel sens elle s'améliore, ce qui permet de comparer automatiquement le bilan initial et le bilan final.
 */
public final class ReferentielReeducation {

    private ReferentielReeducation() {}

    // ------------------------------------------------------------------ CIF

    public enum Composante {
        b("Fonctions organiques"), s("Structures anatomiques"), d("Activités et participation"), e("Facteurs environnementaux");

        public final String libelle;

        Composante(String libelle) { this.libelle = libelle; }
    }

    /** Une catégorie de la CIF. {@code readaptation} : fait partie de l'ensemble réadaptation de l'OMS (30 catégories). */
    public record CategorieCif(String code, String libelle, Composante composante, boolean readaptation) {}

    /** Qualificatif CIF : 0 à 4 ; 8 = non précisé, 9 = sans objet. */
    public record Qualificatif(int valeur, String libelle, String etendue) {}

    public static final List<Qualificatif> QUALIFICATIFS = List.of(
            new Qualificatif(0, "Aucun problème", "0 à 4 %"),
            new Qualificatif(1, "Problème léger", "5 à 24 %"),
            new Qualificatif(2, "Problème modéré", "25 à 49 %"),
            new Qualificatif(3, "Problème grave", "50 à 95 %"),
            new Qualificatif(4, "Problème total", "96 à 100 %"),
            new Qualificatif(8, "Non précisé", ""),
            new Qualificatif(9, "Sans objet", ""));

    private static final Set<String> ENSEMBLE_READAPTATION = Set.of(
            "b130", "b134", "b152", "b280", "b455", "b620", "b640", "b710", "b730",
            "d230", "d240", "d410", "d415", "d420", "d450", "d455", "d465", "d470", "d510", "d520", "d530", "d540", "d550", "d570",
            "d640", "d660", "d710", "d770", "d850", "d920");

    public static final List<CategorieCif> CIF;
    private static final Map<String, CategorieCif> CIF_PAR_CODE;

    static {
        String[][] lignes = {
                {"b110", "Fonctions de la conscience"}, {"b114", "Fonctions d'orientation"}, {"b117", "Fonctions intellectuelles"},
                {"b130", "Fonctions de l'énergie et des pulsions"}, {"b134", "Fonctions du sommeil"}, {"b140", "Fonctions de l'attention"},
                {"b144", "Fonctions de la mémoire"}, {"b152", "Fonctions émotionnelles"}, {"b164", "Fonctions cognitives de niveau supérieur"},
                {"b167", "Fonctions mentales du langage"}, {"b210", "Fonctions visuelles"}, {"b230", "Fonctions auditives"},
                {"b235", "Fonctions vestibulaires (équilibre)"}, {"b260", "Fonctions proprioceptives"}, {"b265", "Fonctions du toucher"},
                {"b280", "Sensation de douleur"}, {"b310", "Fonctions de la voix"}, {"b320", "Fonctions d'articulation des sons"},
                {"b410", "Fonctions cardiaques"}, {"b420", "Fonctions de la pression artérielle"}, {"b440", "Fonctions respiratoires"},
                {"b445", "Fonctions des muscles respiratoires"}, {"b450", "Fonctions respiratoires supplémentaires (toux, désencombrement)"},
                {"b455", "Fonctions de tolérance à l'effort"}, {"b510", "Fonctions d'ingestion (déglutition)"}, {"b525", "Fonctions de défécation"},
                {"b620", "Fonctions urinaires"}, {"b640", "Fonctions sexuelles"}, {"b710", "Fonctions de la mobilité des articulations"},
                {"b715", "Fonctions de la stabilité des articulations"}, {"b730", "Fonctions de la puissance musculaire"},
                {"b735", "Fonctions du tonus musculaire"}, {"b740", "Fonctions de l'endurance musculaire"}, {"b750", "Fonctions des réflexes moteurs"},
                {"b760", "Fonctions de contrôle des mouvements volontaires"}, {"b765", "Fonctions relatives aux mouvements involontaires"},
                {"b770", "Fonctions relatives au type de démarche"}, {"b810", "Fonctions protectrices de la peau"},

                {"s110", "Structure du cerveau"}, {"s120", "Moelle épinière et structures connexes"}, {"s430", "Structure de l'appareil respiratoire"},
                {"s710", "Structure de la tête et du cou"}, {"s720", "Structure de la région de l'épaule"}, {"s730", "Structure du membre supérieur"},
                {"s740", "Structure de la région pelvienne"}, {"s750", "Structure du membre inférieur"}, {"s760", "Structure du tronc (rachis)"},
                {"s810", "Structure de la peau"},

                {"d155", "Acquérir un savoir-faire"}, {"d175", "Résoudre des problèmes"}, {"d210", "Entreprendre une tâche unique"},
                {"d230", "Effectuer la routine quotidienne"}, {"d240", "Gérer le stress et autres exigences psychologiques"},
                {"d310", "Communiquer – recevoir des messages parlés"}, {"d330", "Parler"}, {"d410", "Changer la position corporelle de base"},
                {"d415", "Maintenir la position du corps"}, {"d420", "Se transférer"}, {"d430", "Soulever et porter des objets"},
                {"d440", "Activités de motricité fine (main)"}, {"d445", "Utilisation des mains et des bras"}, {"d450", "Marcher"},
                {"d455", "Se déplacer (courir, monter, sauter)"}, {"d460", "Se déplacer dans différents lieux"},
                {"d465", "Se déplacer avec un équipement (béquilles, fauteuil)"}, {"d470", "Utiliser des moyens de transport"},
                {"d510", "Se laver"}, {"d520", "Prendre soin de parties de son corps"}, {"d530", "Aller aux toilettes"}, {"d540", "S'habiller"},
                {"d550", "Manger"}, {"d560", "Boire"}, {"d570", "Prendre soin de sa santé"}, {"d620", "Acquérir des produits et des services"},
                {"d630", "Préparer des repas"}, {"d640", "Faire le ménage"}, {"d660", "Aider les autres"},
                {"d710", "Interactions de base avec autrui"}, {"d760", "Relations familiales"}, {"d770", "Relations intimes"},
                {"d820", "Scolarité"}, {"d850", "Travail rémunéré"}, {"d920", "Récréation et loisirs"}, {"d930", "Religion et spiritualité"},

                {"e110", "Produits pour la consommation personnelle (médicaments)"},
                {"e115", "Produits et systèmes techniques pour la vie quotidienne"},
                {"e120", "Aides techniques à la mobilité (cannes, déambulateur, fauteuil roulant)"},
                {"e150", "Accessibilité des bâtiments publics"}, {"e155", "Accessibilité du logement"}, {"e310", "Famille proche"},
                {"e320", "Amis"}, {"e340", "Aidants et assistants personnels"}, {"e355", "Professionnels de santé"},
                {"e410", "Attitudes de la famille proche"}, {"e460", "Attitudes de la société"}, {"e540", "Services de transport"},
                {"e570", "Services de sécurité sociale et mutuelles"}, {"e580", "Services et politiques de santé"},
        };
        List<CategorieCif> liste = new ArrayList<>();
        for (String[] l : lignes) {
            liste.add(new CategorieCif(l[0], l[1], Composante.valueOf(l[0].substring(0, 1)), ENSEMBLE_READAPTATION.contains(l[0])));
        }
        CIF = List.copyOf(liste);
        Map<String, CategorieCif> parCode = new LinkedHashMap<>();
        CIF.forEach(c -> parCode.put(c.code(), c));
        CIF_PAR_CODE = Collections.unmodifiableMap(parCode);
    }

    public static Optional<CategorieCif> cif(String code) {
        return code == null ? Optional.empty() : Optional.ofNullable(CIF_PAR_CODE.get(code.strip().toLowerCase(Locale.ROOT)));
    }

    // ------------------------------------------------------------------ Mesures

    public enum Groupe {
        DOULEUR("Douleur"), MOBILITE("Mobilité articulaire"), FORCE("Force musculaire (MRC)"), AUTONOMIE("Autonomie (indice de Barthel)"),
        MARCHE("Marche et équilibre"), RESPIRATOIRE("Respiratoire"), GLOBAL("Handicap global");

        public final String libelle;

        Groupe(String libelle) { this.libelle = libelle; }
    }

    /** HAUSSE : une valeur plus haute est un progrès (force, marche) ; BAISSE : plus basse est un progrès (douleur, TUG). */
    public enum Sens { HAUSSE, BAISSE }

    /** Un choix possible d'une mesure à valeurs fixes (item du Barthel, niveau du Rankin…). */
    public record Choix(int valeur, String libelle) {}

    /**
     * Définition d'une mesure. {@code normale} : valeur de référence d'un adulte sain (amplitude normale, score maximal) ;
     * {@code seuil} : au-delà (ou en deçà selon le sens) la valeur signale un risque ; {@code choix} vide = valeur libre.
     */
    public record Mesure(String code, String libelle, Groupe groupe, String unite, double min, double max, Sens sens, Double normale,
                         Double seuil, String aide, List<Choix> choix) {
        public boolean valide(double valeur) {
            if (valeur < min || valeur > max) return false;
            return choix.isEmpty() || choix.stream().anyMatch(c -> c.valeur() == valeur);
        }
    }

    public static final List<Mesure> MESURES;
    private static final Map<String, Mesure> MESURES_PAR_CODE;
    /** Items de l'indice de Barthel, dans l'ordre de la grille. */
    public static final List<String> ITEMS_BARTHEL;

    static {
        List<Mesure> liste = new ArrayList<>();
        liste.add(new Mesure("EVA", "Douleur (EVA / échelle numérique)", Groupe.DOULEUR, "/10", 0, 10, Sens.BAISSE, 0d, 4d,
                "0 = aucune douleur, 10 = douleur maximale imaginable. À partir de 4, la douleur gêne les activités.", List.of()));

        // Goniométrie : amplitudes de référence de l'adulte (valeurs usuelles AAOS).
        Object[][] gonio = {
                {"EPAULE", "Épaule", "FLEXION", "flexion", 180}, {"EPAULE", "Épaule", "EXTENSION", "extension", 60},
                {"EPAULE", "Épaule", "ABDUCTION", "abduction", 180}, {"EPAULE", "Épaule", "ROT_EXT", "rotation externe", 90},
                {"EPAULE", "Épaule", "ROT_INT", "rotation interne", 70}, {"COUDE", "Coude", "FLEXION", "flexion", 150},
                {"POIGNET", "Poignet", "FLEXION", "flexion", 80}, {"POIGNET", "Poignet", "EXTENSION", "extension", 70},
                {"HANCHE", "Hanche", "FLEXION", "flexion", 120}, {"HANCHE", "Hanche", "EXTENSION", "extension", 30},
                {"HANCHE", "Hanche", "ABDUCTION", "abduction", 45}, {"HANCHE", "Hanche", "ROT_INT", "rotation interne", 45},
                {"HANCHE", "Hanche", "ROT_EXT", "rotation externe", 45}, {"GENOU", "Genou", "FLEXION", "flexion", 135},
                {"CHEVILLE", "Cheville", "DORSALE", "flexion dorsale", 20}, {"CHEVILLE", "Cheville", "PLANTAIRE", "flexion plantaire", 50},
        };
        for (Object[] g : gonio) {
            for (String cote : List.of("D", "G")) {
                liste.add(new Mesure("GONIO." + g[0] + "." + g[2] + "." + cote, g[1] + " · " + g[3] + cote(cote), Groupe.MOBILITE, "°", 0, 200, Sens.HAUSSE,
                        ((Integer) g[4]).doubleValue(), null, "Amplitude active mesurée au goniomètre. Normale de l'adulte : " + g[4] + "°.", List.of()));
            }
        }
        for (String[] f : new String[][]{{"COUDE", "Coude"}, {"GENOU", "Genou"}}) {
            for (String cote : List.of("D", "G")) {
                liste.add(new Mesure("GONIO." + f[0] + ".FLESSUM." + cote, f[1] + " · déficit d'extension (flessum)" + cote(cote), Groupe.MOBILITE, "°", 0, 120, Sens.BAISSE, 0d, 10d,
                        "Degrés qui manquent pour tendre complètement l'articulation. 0° = extension complète.", List.of()));
            }
        }
        liste.add(new Mesure("DDS", "Distance doigts-sol (souplesse du rachis)", Groupe.MOBILITE, "cm", 0, 100, Sens.BAISSE, 0d, 15d,
                "Debout, jambes tendues, le patient se penche en avant : distance entre le bout des doigts et le sol.", List.of()));

        // Testing musculaire, cotation MRC de 0 à 5.
        List<Choix> mrc = List.of(new Choix(0, "0 · aucune contraction"), new Choix(1, "1 · contraction sans mouvement"),
                new Choix(2, "2 · mouvement sans pesanteur"), new Choix(3, "3 · mouvement contre la pesanteur"),
                new Choix(4, "4 · contre une résistance"), new Choix(5, "5 · force normale"));
        String[][] muscles = {{"DELTOIDE", "Deltoïde (lever le bras)"}, {"BICEPS", "Biceps (plier le coude)"}, {"TRICEPS", "Triceps (tendre le coude)"},
                {"POIGNET", "Extenseurs du poignet"}, {"PREHENSION", "Fléchisseurs des doigts (serrer)"}, {"PSOAS", "Fléchisseurs de hanche"},
                {"MOYEN_FESSIER", "Moyen fessier (écarter la jambe)"}, {"QUADRICEPS", "Quadriceps (tendre le genou)"},
                {"ISCHIOS", "Ischio-jambiers (plier le genou)"}, {"RELEVEURS", "Releveurs du pied (tibial antérieur)"},
                {"TRICEPS_SURAL", "Triceps sural (pointe des pieds)"}};
        for (String[] m : muscles) {
            for (String cote : List.of("D", "G")) {
                liste.add(new Mesure("MRC." + m[0] + "." + cote, m[1] + cote(cote), Groupe.FORCE, "/5", 0, 5,
                        Sens.HAUSSE, 5d, 3d, "Cotation MRC : 3 = le patient vainc la pesanteur.", mrc));
            }
        }

        // Indice de Barthel (version sur 100 points).
        Object[][] barthel = {
                {"ALIMENTATION", "Alimentation", new Choix[]{new Choix(0, "Incapable"), new Choix(5, "A besoin d'aide (couper, tartiner)"), new Choix(10, "Autonome")}},
                {"BAIN", "Bain ou douche", new Choix[]{new Choix(0, "Dépendant"), new Choix(5, "Autonome")}},
                {"TOILETTE", "Soins personnels (visage, dents, rasage, cheveux)", new Choix[]{new Choix(0, "A besoin d'aide"), new Choix(5, "Autonome")}},
                {"HABILLAGE", "Habillage", new Choix[]{new Choix(0, "Dépendant"), new Choix(5, "A besoin d'aide, fait la moitié seul"), new Choix(10, "Autonome (boutons, lacets)")}},
                {"SELLES", "Contrôle des selles", new Choix[]{new Choix(0, "Incontinent"), new Choix(5, "Accident occasionnel"), new Choix(10, "Continent")}},
                {"URINES", "Contrôle de la vessie", new Choix[]{new Choix(0, "Incontinent ou sondé"), new Choix(5, "Accident occasionnel"), new Choix(10, "Continent")}},
                {"WC", "Utilisation des toilettes", new Choix[]{new Choix(0, "Dépendant"), new Choix(5, "A besoin d'aide"), new Choix(10, "Autonome")}},
                {"TRANSFERTS", "Transferts lit-fauteuil", new Choix[]{new Choix(0, "Incapable"), new Choix(5, "Grande aide (1 ou 2 personnes)"), new Choix(10, "Petite aide ou surveillance"), new Choix(15, "Autonome")}},
                {"DEPLACEMENTS", "Déplacements (50 mètres)", new Choix[]{new Choix(0, "Immobile"), new Choix(5, "En fauteuil roulant, autonome"), new Choix(10, "Marche avec aide d'une personne"), new Choix(15, "Marche seul (aide technique permise)")}},
                {"ESCALIERS", "Escaliers", new Choix[]{new Choix(0, "Incapable"), new Choix(5, "A besoin d'aide"), new Choix(10, "Autonome")}},
        };
        List<String> items = new ArrayList<>();
        for (Object[] b : barthel) {
            Choix[] choix = (Choix[]) b[2];
            int max = choix[choix.length - 1].valeur();
            items.add("BARTHEL." + b[0]);
            liste.add(new Mesure("BARTHEL." + b[0], (String) b[1], Groupe.AUTONOMIE, "pts", 0, max, Sens.HAUSSE, (double) max, null,
                    "Item de l'indice de Barthel : cotez ce que le patient fait réellement, pas ce qu'il pourrait faire.", List.of(choix)));
        }
        ITEMS_BARTHEL = List.copyOf(items);

        liste.add(new Mesure("TUG", "Timed Up and Go", Groupe.MARCHE, "s", 0, 600, Sens.BAISSE, 10d, 13.5,
                "Se lever d'une chaise, marcher 3 m, faire demi-tour, revenir s'asseoir. Plus de 13,5 secondes : risque de chute.", List.of()));
        liste.add(new Mesure("TM6", "Test de marche de 6 minutes", Groupe.MARCHE, "m", 0, 1200, Sens.HAUSSE, 500d, 300d,
                "Distance parcourue en 6 minutes sur un couloir de 30 m. Moins de 300 m : capacité d'effort très réduite.", List.of()));
        liste.add(new Mesure("PERIMETRE", "Périmètre de marche", Groupe.MARCHE, "m", 0, 100_000, Sens.HAUSSE, null, null,
                "Distance que le patient parcourt sans s'arrêter (douleur, fatigue).", List.of()));
        liste.add(new Mesure("BERG", "Échelle d'équilibre de Berg", Groupe.MARCHE, "/56", 0, 56, Sens.HAUSSE, 56d, 45d,
                "14 épreuves cotées de 0 à 4. Moins de 45 : risque de chute élevé.", List.of()));
        liste.add(new Mesure("BORG", "Essoufflement à l'effort (Borg modifiée)", Groupe.RESPIRATOIRE, "/10", 0, 10, Sens.BAISSE, 0d, 5d,
                "0 = aucun essoufflement, 10 = maximal. Notez à la fin de l'effort.", List.of()));
        liste.add(new Mesure("RANKIN", "Échelle de Rankin modifiée", Groupe.GLOBAL, "", 0, 6, Sens.BAISSE, 0d, 3d,
                "Handicap global après un AVC ou une atteinte neurologique.", List.of(
                new Choix(0, "0 · aucun symptôme"), new Choix(1, "1 · symptômes sans incapacité"), new Choix(2, "2 · handicap léger, autonome"),
                new Choix(3, "3 · handicap modéré, marche sans aide"), new Choix(4, "4 · ne marche pas sans aide"),
                new Choix(5, "5 · alité, soins permanents"), new Choix(6, "6 · décès"))));
        liste.add(new Mesure("GMFCS", "GMFCS (motricité de l'enfant IMC)", Groupe.GLOBAL, "niveau", 1, 5, Sens.BAISSE, 1d, null,
                "Classification de la motricité globale de l'enfant atteint de paralysie cérébrale.", List.of(
                new Choix(1, "I · marche sans restriction"), new Choix(2, "II · marche avec limitations"),
                new Choix(3, "III · marche avec une aide technique"), new Choix(4, "IV · mobilité autonome limitée"),
                new Choix(5, "V · transporté en fauteuil"))));
        MESURES = List.copyOf(liste);
        Map<String, Mesure> parCode = new LinkedHashMap<>();
        MESURES.forEach(m -> parCode.put(m.code(), m));
        MESURES_PAR_CODE = Collections.unmodifiableMap(parCode);
    }

    private static String cote(String cote) { return cote.equals("D") ? " · côté droit" : " · côté gauche"; }

    public static Optional<Mesure> mesure(String code) {
        return code == null ? Optional.empty() : Optional.ofNullable(MESURES_PAR_CODE.get(code.strip().toUpperCase(Locale.ROOT)));
    }

    /** Indice de Barthel quand les 10 items sont cotés, sinon {@code null}. */
    public static Integer barthel(Map<String, Double> mesures) {
        int total = 0;
        for (String item : ITEMS_BARTHEL) {
            Double v = mesures.get(item);
            if (v == null) return null;
            total += v.intValue();
        }
        return total;
    }

    /** Lecture de l'indice de Barthel (Shah, 1989). */
    public static String lectureBarthel(int score) {
        if (score >= 100) return "Indépendant";
        if (score >= 91) return "Dépendance légère";
        if (score >= 61) return "Dépendance modérée";
        if (score >= 21) return "Dépendance sévère";
        return "Dépendance totale";
    }

    /** Une mesure à risque : au-delà du seuil dans le mauvais sens. */
    public static boolean aRisque(Mesure mesure, double valeur) {
        if (mesure.seuil() == null) return false;
        return mesure.sens() == Sens.BAISSE ? valeur > mesure.seuil() : valeur < mesure.seuil();
    }

    // ------------------------------------------------------------------ Objectifs (GAS)

    /** Échelle d'atteinte des objectifs (Goal Attainment Scaling, Kiresuk et Sherman). */
    public static final List<Choix> GAS = List.of(
            new Choix(-2, "Bien en dessous de l'attendu"), new Choix(-1, "Un peu en dessous de l'attendu"), new Choix(0, "Résultat attendu atteint"),
            new Choix(1, "Un peu au-dessus de l'attendu"), new Choix(2, "Bien au-dessus de l'attendu"));

    /**
     * Score T de Kiresuk et Sherman, objectifs de même poids et corrélation de 0,3 :
     * T = 50 + 10 Σx / √(0,7 n + 0,3 n²). 50 = objectifs atteints comme prévu.
     */
    public static Integer scoreT(List<Integer> scores) {
        if (scores.isEmpty()) return null;
        int n = scores.size();
        double somme = scores.stream().mapToInt(Integer::intValue).sum();
        return (int) Math.round(50 + 10 * somme / Math.sqrt(0.7 * n + 0.3 * n * n));
    }
}
