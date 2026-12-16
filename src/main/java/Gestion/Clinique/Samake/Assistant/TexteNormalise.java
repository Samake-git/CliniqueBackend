package Gestion.Clinique.Samake.Assistant;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Normalisation française déterministe : minuscules, sans accents, ponctuation retirée, mots vides écartés
 * et racinisation légère (pluriels, quelques suffixes). Aucune allocation hors du texte lui-même.
 */
public final class TexteNormalise {
    private static final Pattern DIACRITIQUES = Pattern.compile("\\p{M}+");
    private static final Pattern NON_ALPHANUM = Pattern.compile("[^a-z0-9]+");
    private static final Set<String> MOTS_VIDES = Set.of(
        "a", "au", "aux", "avec", "ce", "ces", "cet", "cette", "d", "dans", "de", "des", "du", "en", "et", "il", "elle", "je",
        "j", "l", "la", "le", "les", "leur", "lui", "ma", "mon", "mes", "me", "m", "ne", "nous", "on", "ou", "par", "pas",
        "pour", "qu", "que", "qui", "sa", "se", "ses", "son", "sur", "ta", "te", "ton", "tu", "un", "une", "vous", "votre",
        "vos", "y", "s", "t", "c", "est", "suis", "sont", "ai", "as", "svp", "stp", "merci", "bonjour", "bonsoir", "salut",
        "moi", "toi", "veux", "voudrais", "voulais", "peux", "pouvez", "peut", "aimerais", "faut", "besoin", "plait", "sil");

    private TexteNormalise() {}

    /** Minuscules, accents retirés, tout ce qui n'est pas lettre ou chiffre remplacé par une espace. */
    public static String plat(String texte) {
        if (texte == null) return "";
        String sansAccents = DIACRITIQUES.matcher(Normalizer.normalize(texte, Normalizer.Form.NFD)).replaceAll("");
        return NON_ALPHANUM.matcher(sansAccents.toLowerCase(Locale.ROOT)).replaceAll(" ").strip();
    }

    /** Mots porteurs de sens, racinisés. */
    public static List<String> mots(String texte) {
        String plat = plat(texte);
        List<String> mots = new ArrayList<>();
        if (plat.isEmpty()) return mots;
        for (String mot : plat.split(" ")) {
            if (mot.isEmpty() || MOTS_VIDES.contains(mot)) continue;
            mots.add(racine(mot));
        }
        return mots;
    }

    /** Racinisation volontairement prudente : mieux vaut deux racines proches que deux mots confondus. */
    static String racine(String mot) {
        if (mot.length() <= 3 || mot.chars().allMatch(Character::isDigit)) return mot;
        String r = mot;
        for (String suffixe : new String[]{"ations", "ation", "ements", "ement", "ments", "ment", "euses", "euse", "eurs", "eur",
                "ites", "ite", "ees", "ee", "es", "er", "ez", "s", "x", "e"}) {
            if (r.endsWith(suffixe) && r.length() - suffixe.length() >= 4) { r = r.substring(0, r.length() - suffixe.length()); break; }
        }
        return r;
    }
}
