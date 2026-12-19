package Gestion.Clinique.Samake.Assistant;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lecture des réponses libres pendant un parcours (montant, âge, sexe, nom). Valeur douteuse : {@code null}, jamais devinée. */
final class Saisies {
    private Saisies() {}

    static final long MONTANT_MAX = 10_000_000L;
    private static final Pattern MONTANT = Pattern.compile("(?<![\\d-])(\\d{1,3}(?:[  .]\\d{3})+|\\d{1,8})\\s*(f\\b|fcfa|francs?|cfa)?",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern AGE = Pattern.compile("(?i)\\b(\\d{1,3})\\s*ans?\\b");
    private static final Pattern MOIS = Pattern.compile("(?i)\\b(\\d{1,2})\\s*mois\\b");
    private static final Pattern NOM_LIBRE = Pattern.compile("^[\\p{L}][\\p{L}'\\-]{0,29}$");
    /** Mots qui ne font jamais partie d'un nom donné en réponse (« Adama Samaké il n'est pas encore enregistré »). */
    private static final Set<String> PAS_UN_NOM = Set.copyOf(List.of("il", "elle", "qui", "n", "ne", "est", "pas", "encore", "enregistre", "enregistrer",
        "enregistree", "inscrit", "nouveau", "nouvelle", "nouvel", "patient", "patiente", "le", "la", "les", "un", "une", "c", "d", "abord",
        "s", "il", "svp", "stp", "merci", "pour", "de", "du", "des", "et", "a", "au", "avec", "son", "sa", "ses", "nom", "prenom", "ans",
        "an", "homme", "femme", "fille", "garcon", "enfant", "bebe", "monsieur", "madame", "mme", "mr", "m", "mlle", "est", "s'appelle",
        "appelle", "appele", "nomme", "je", "on", "vous", "veux", "voudrais", "faut", "creer", "cree", "ajoute", "ajouter", "inscris",
        "inscrire", "consultation", "ticket", "motif", "malade", "malades", "dossier", "fiche", "medical", "creer", "ouvrir",
        "ouvre", "inscription", "faut", "enregistre", "enregistrez", "voici", "oui", "non"));
    private static final Pattern CORRECTION = Pattern.compile(
        "^(non|nan|pas ca|pas cela)\\b|\\b(je parle|je ne parle pas|je parle pas|je veux plutot|plutot|autre chose|je voulais|je veux dire"
        + "|ce n est pas|c est pas|je ne veux pas|je veux pas|pas de patient|pas un patient|c est un motif|change)\\b");

    /** Montant en FCFA : « 5000 », « 5 000 F », « 3.500 fcfa ». « gratuit » vaut 0. */
    static Long montant(String texte) {
        String plat = TexteNormalise.plat(texte);
        if (plat.matches(".*\\b(gratuit\\w*|gratuite)\\b.*")) return 0L;
        Matcher m = MONTANT.matcher(texte);
        Long trouve = null;
        while (m.find()) {
            // un âge ou une date ne sont pas des prix
            String apres = texte.substring(m.end()).stripLeading().toLowerCase(Locale.ROOT);
            if (apres.startsWith("an") || apres.startsWith("mois") || apres.startsWith("jour")) continue;
            long v;
            try { v = Long.parseLong(m.group(1).replaceAll("\\D", "")); } catch (NumberFormatException e) { continue; }
            if (v < 0 || v > MONTANT_MAX) return null;
            if (m.group(2) != null) return v; // montant explicitement en francs : prioritaire
            if (trouve == null) trouve = v;
        }
        return trouve;
    }

    /** Âge en années : « 30 ans », « 8 mois » (→ 0), ou un nombre seul quand on vient de demander l'âge. */
    static Integer age(String texte, boolean nombreSeulAccepte) {
        Matcher m = AGE.matcher(texte);
        if (m.find()) return borne(Integer.parseInt(m.group(1)));
        if (MOIS.matcher(texte).find()) return 0;
        if (nombreSeulAccepte && texte.strip().matches("\\d{1,3}")) return borne(Integer.parseInt(texte.strip()));
        return null;
    }

    private static Integer borne(int age) { return age >= 0 && age <= 120 ? age : null; }

    static String sexe(String texte) {
        String plat = " " + TexteNormalise.plat(texte) + " ";
        boolean f = plat.matches(".* (femme|feminin|fille|dame|madame|mme|mlle|f|patiente|elle) .*");
        boolean h = plat.matches(".* (homme|masculin|garcon|monsieur|mr|m|il|lui) .*");
        if (f == h) return null;
        return f ? "Femme" : "Homme";
    }

    /** Nom donné en réponse libre : les premiers mots qui ressemblent à un nom (2 à 4), avant tout mot de phrase. */
    static String nomLibre(String texte) { return nomLibre(texte, false); }

    /** @param majusculeExigee dans une phrase libre (pas une réponse), un nom commence par une majuscule. */
    static String nomLibre(String texte, boolean majusculeExigee) {
        List<String> retenus = new ArrayList<>();
        for (String mot : texte.strip().split("[\\s,;:.!?]+")) {
            if (mot.isEmpty()) continue;
            String plat = TexteNormalise.plat(mot);
            if (PAS_UN_NOM.contains(plat) || plat.contains(" ")) { if (!retenus.isEmpty()) break; else continue; }
            if (!NOM_LIBRE.matcher(mot).matches()) break;
            if (majusculeExigee && retenus.isEmpty() && !Character.isUpperCase(mot.charAt(0))) continue;
            retenus.add(mot);
            if (retenus.size() == 4) break;
        }
        return retenus.isEmpty() ? null : String.join(" ", retenus);
    }

    /** « Non, je parle de… », « plutôt… » : l'utilisateur corrige la conversation au lieu de répondre à la question. */
    static boolean correction(String texte) {
        return CORRECTION.matcher(TexteNormalise.plat(texte)).find();
    }

    /** Première lettre en majuscule pour chaque partie (« adama samaké » → « Adama Samaké »). */
    static String capitaliser(String nom) {
        StringBuilder b = new StringBuilder();
        boolean debut = true;
        for (char c : nom.toCharArray()) {
            b.append(debut ? Character.toUpperCase(c) : Character.toLowerCase(c));
            debut = c == ' ' || c == '-' || c == '\'';
        }
        return b.toString();
    }
}
