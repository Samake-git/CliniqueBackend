package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.PrescriptionDetail;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Écriture en toutes lettres d’une posologie saisie en abrégé : « 1 comp », « 3 », « 3 » devient
 * « 1 comprimé », « 3 fois par jour », « 3 jours » ; la quantité à acheter est calculée quand elle manque.
 * Les mêmes règles tournent dans le formulaire (prescription/posologie.ts) pour que le médecin voie le résultat.
 */
public final class Posologie {
    private Posologie() {}

    /** Abréviations courantes → unité au singulier. */
    private static final Map<String, String> UNITES = Map.ofEntries(
            Map.entry("comp", "comprimé"), Map.entry("cp", "comprimé"), Map.entry("cpr", "comprimé"), Map.entry("cps", "comprimé"),
            Map.entry("comprime", "comprimé"), Map.entry("comprimes", "comprimé"),
            Map.entry("gel", "gélule"), Map.entry("gelule", "gélule"), Map.entry("gelules", "gélule"), Map.entry("gelu", "gélule"),
            Map.entry("sach", "sachet"), Map.entry("sachet", "sachet"), Map.entry("sachets", "sachet"), Map.entry("sct", "sachet"),
            Map.entry("amp", "ampoule"), Map.entry("ampoule", "ampoule"), Map.entry("ampoules", "ampoule"),
            Map.entry("supp", "suppositoire"), Map.entry("suppo", "suppositoire"), Map.entry("suppositoire", "suppositoire"),
            Map.entry("ov", "ovule"), Map.entry("ovule", "ovule"),
            Map.entry("cam", "cuillère-mesure"), Map.entry("cm", "cuillère-mesure"), Map.entry("mesure", "cuillère-mesure"),
            Map.entry("cac", "cuillère à café"), Map.entry("cc", "cuillère à café"),
            Map.entry("cas", "cuillère à soupe"), Map.entry("cs", "cuillère à soupe"),
            Map.entry("gtt", "goutte"), Map.entry("gte", "goutte"), Map.entry("goutte", "goutte"), Map.entry("gouttes", "goutte"),
            Map.entry("bouf", "bouffée"), Map.entry("bouffee", "bouffée"), Map.entry("bouffees", "bouffée"), Map.entry("puff", "bouffée"),
            Map.entry("app", "application"), Map.entry("appl", "application"), Map.entry("application", "application"),
            Map.entry("ml", "ml"), Map.entry("caps", "capsule"), Map.entry("capsule", "capsule"));

    private static final Pattern NOMBRE = Pattern.compile("^\\s*(½|\\d+(?:[.,]\\d+)?)\\s*(.*)$");

    /** Complète la ligne : dose, fréquence, durée et consigne en toutes lettres ; quantité calculée si absente. */
    public static void completer(PrescriptionDetail ligne, String presentation) {
        ligne.setDosage(dose(ligne.getDosage(), ligne.getForme()));
        ligne.setFrequence(frequence(ligne.getFrequence()));
        ligne.setDuree(duree(ligne.getDuree()));
        ligne.setInstructions(consigne(ligne.getInstructions()));
        if (ligne.getQuantite() == null || ligne.getQuantite().isBlank()) {
            String calcul = quantite(ligne.getDosage(), ligne.getFrequence(), ligne.getDuree(), presentation);
            if (!calcul.isEmpty()) ligne.setQuantite(calcul);
        }
    }

    /** Unité par défaut d’une forme quand la dose n’est qu’un nombre. */
    static String uniteDeForme(String forme) {
        String f = OrdonnanceService.normaliser(forme);
        if (f.contains("gelule")) return "gélule";
        if (f.contains("comprime")) return "comprimé";
        if (f.contains("sachet")) return "sachet";
        if (f.contains("capsule")) return "capsule";
        if (f.contains("suppositoire")) return "suppositoire";
        if (f.contains("ovule") || f.contains("vaginal")) return "ovule";
        if (f.contains("injectable")) return "ampoule";
        if (f.contains("collyre") || f.contains("goutte")) return "goutte";
        if (f.contains("aerosol")) return "bouffée";
        if (f.contains("creme") || f.contains("pommade") || f.contains("gel")) return "application";
        if (f.contains("sirop") || f.contains("suspension") || f.contains("solution") || f.contains("perfusion")) return "ml";
        return "comprimé";
    }

    public static String dose(String saisie, String forme) {
        if (vide(saisie)) return saisie;
        Matcher m = NOMBRE.matcher(saisie.trim());
        if (!m.matches()) return saisie.trim();
        String nombre = m.group(1).replace('.', ',');
        String reste = m.group(2).trim();
        String cle = OrdonnanceService.normaliser(reste).replaceAll("[.\\s]+$", "");
        String unite;
        if (cle.isEmpty()) unite = uniteDeForme(forme);
        else if (UNITES.containsKey(cle)) unite = UNITES.get(cle);
        else return saisie.trim();
        return nombre + " " + pluriel(unite, valeur(nombre));
    }

    public static String frequence(String saisie) {
        if (vide(saisie)) return saisie;
        String f = OrdonnanceService.normaliser(saisie).replaceAll("\\s+", " ");
        Matcher fois = Pattern.compile("^x?\\s*(\\d+)\\s*(x|fois|f|/j|/ ?jour|x/j|fois/j|fois par jour|par jour)?$").matcher(f);
        if (fois.matches()) return fois.group(1) + " fois par jour";
        Matcher heures = Pattern.compile("^(?:toutes les |tles |/)?\\s*(\\d+)\\s*h(?:eures?)?$").matcher(f);
        if (heures.matches()) return "Toutes les " + heures.group(1) + " heures";
        if (f.matches("^(m|matin)\\s*(et|-|/)?\\s*(s|soir)$")) return "Matin et soir";
        if (f.matches("^(m|matin)\\s*(,|-|/)?\\s*(mi|midi)\\s*(et|-|/)?\\s*(s|soir)$")) return "Matin, midi et soir";
        if (f.equals("sb") || f.equals("si besoin")) return "Si besoin";
        if (f.equals("du") || f.equals("dose unique")) return "Dose unique";
        return saisie.trim();
    }

    public static String duree(String saisie) {
        if (vide(saisie)) return saisie;
        String d = OrdonnanceService.normaliser(saisie).replaceAll("^pendant\\s+", "").trim();
        Matcher m = Pattern.compile("^(\\d+)\\s*(j|jr|jrs|jour|jours|s|sem|semaine|semaines|m|mois)?$").matcher(d);
        if (!m.matches()) return saisie.trim();
        int n = Integer.parseInt(m.group(1));
        String unite = m.group(2) == null ? "j" : m.group(2);
        if (unite.startsWith("s")) return n + (n > 1 ? " semaines" : " semaine");
        if (unite.startsWith("m")) return n + " mois";
        return n + (n > 1 ? " jours" : " jour");
    }

    public static String consigne(String saisie) {
        if (vide(saisie)) return saisie;
        String c = OrdonnanceService.normaliser(saisie).replaceAll("\\s+", " ");
        if (c.matches("^(ap|apr|apres)\\.? ?(le |les )?repas$")) return "Après le repas";
        if (c.matches("^(av|avt|avant)\\.? ?(le |les )?repas$")) return "Avant le repas";
        if (c.matches("^(aj|a jeun|a j)$")) return "À jeun";
        if (c.matches("^(au )?coucher$")) return "Au coucher";
        if (c.matches("^(pdt|pendant) (le |les )?repas$")) return "Pendant le repas";
        String t = saisie.trim();
        return t.substring(0, 1).toUpperCase(Locale.FRENCH) + t.substring(1);
    }

    /** « 1 gélule », « 3 fois par jour », « 7 jours », « Boîte de 12 » → « 21 gélules, soit 2 boîtes de 12 ». */
    public static String quantite(String dose, String frequence, String duree, String presentation) {
        if (vide(dose)) return "";
        Matcher m = NOMBRE.matcher(dose.trim());
        if (!m.matches()) return "";
        double parPrise = valeur(m.group(1).replace('.', ','));
        String unite = singulier(m.group(2).trim());
        if (unite.isEmpty()) return "";
        Double prises = prisesParJour(frequence);
        Integer jours = jours(duree);
        double total;
        if (prises != null && prises == 0) total = parPrise;
        else if (prises == null || jours == null) return "";
        else total = parPrise * prises * jours;
        long arrondi = (long) Math.ceil(total);
        String quantite = arrondi + " " + pluriel(unite, arrondi);
        String conditionnement = conditionnement(arrondi, unite, presentation);
        return conditionnement.isEmpty() ? quantite : quantite + ", soit " + conditionnement;
    }

    /** « Boîte de 20 » / « Flacon de 100 ml » : nombre de boîtes ou flacons à acheter. */
    static String conditionnement(long total, String unite, String presentation) {
        if (vide(presentation)) return "";
        Matcher p = Pattern.compile("(?i)^\\s*([\\p{L}]+)\\D*?(\\d+)\\s*(ml)?").matcher(presentation.trim());
        if (!p.find()) return "";
        String contenant = p.group(1).toLowerCase(Locale.FRENCH);
        int contenance = Integer.parseInt(p.group(2));
        boolean enMl = p.group(3) != null;
        if (contenance <= 0 || enMl != unite.equals("ml")) return "";
        long nombre = (long) Math.ceil((double) total / contenance);
        String pluriel = nombre > 1 ? (contenant.endsWith("s") || contenant.endsWith("x") ? contenant : contenant + "s") : contenant;
        return nombre + " " + pluriel + " de " + contenance + (enMl ? " ml" : "");
    }

    static Double prisesParJour(String frequence) {
        String f = OrdonnanceService.normaliser(frequence);
        if (f.contains("dose unique")) return 0.0;
        if (f.contains("matin, midi et soir")) return 3.0;
        if (f.contains("matin et soir")) return 2.0;
        if (f.contains("au coucher")) return 1.0;
        Matcher h = Pattern.compile("toutes les (\\d+) ?h").matcher(f);
        if (h.find()) return Math.floor(24.0 / Integer.parseInt(h.group(1)));
        Matcher fois = Pattern.compile("(\\d+) ?fois par jour").matcher(f);
        return fois.find() ? Double.valueOf(fois.group(1)) : null;
    }

    static Integer jours(String duree) {
        String d = OrdonnanceService.normaliser(duree);
        Matcher m = Pattern.compile("(\\d+) ?(jour|semaine|mois)").matcher(d);
        if (!m.find()) return null;
        int n = Integer.parseInt(m.group(1));
        return switch (m.group(2)) { case "semaine" -> n * 7; case "mois" -> n * 30; default -> n; };
    }

    private static String singulier(String unite) {
        String u = unite.toLowerCase(Locale.FRENCH);
        for (String connue : java.util.List.of("comprimé", "gélule", "sachet", "capsule", "suppositoire", "ampoule", "ovule", "ml")) {
            if (u.startsWith(connue)) return connue;
        }
        return "";
    }

    private static String pluriel(String unite, double nombre) {
        if (nombre <= 1 || unite.equals("ml")) return unite;
        if (unite.startsWith("cuillère")) return unite.replaceFirst("cuillère", "cuillères");
        return unite + "s";
    }

    private static double valeur(String nombre) {
        if (nombre.startsWith("½")) return 0.5;
        try { return Double.parseDouble(nombre.replace(',', '.')); } catch (NumberFormatException e) { return 1; }
    }

    private static boolean vide(String texte) {
        return texte == null || texte.isBlank();
    }
}
