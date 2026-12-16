package Gestion.Clinique.Samake.Assistant;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Concepts du métier ajoutés au texte avant la classification : « inscris ce monsieur », « enregistre le bébé » et
 * « nouveau patient » partagent alors les mêmes marques (kycreer, kypatient). La classification généralise ainsi aux
 * phrases jamais vues au lieu de dépendre des exemples exacts. Chaque indice trouvé ajoute une marque : deux indices
 * d'argent (« donné 10 000 au taxi ») pèsent plus qu'un seul (« payé ? »).
 */
final class Concepts {
    private static final Map<String, Pattern> CONCEPTS = new LinkedHashMap<>();
    static {
        CONCEPTS.put("kycreer", p("cre\\w*|ajout\\w*|rajout\\w*|enregistr\\w*|inscri\\w*|ouvr\\w*|ouvre|nouve\\w*|nouvo|met|mets|mettre|saisi\\w*|not\\w*"));
        CONCEPTS.put("kypatient", p("patiente?s?|malades?|bebes?|nourrisson\\w*|enfants?|monsieur|dame|madame|vieill\\w*|nouveau ne|ne hier"
            + "|premiere fois|accouchee|enceinte"));
        CONCEPTS.put("kyticket", p("tic?k+e?t\\w*|tiquet\\w*|consul\\w*|visite|file|docteur|medecin|urgen\\w*"));
        CONCEPTS.put("kyargent", p("\\d[\\d ]{2,}\\d|francs?|fcfa|cfa|paye\\w*|paie\\w*|paiement|regle\\w*|donnee? \\d[\\d ]*|donne de l argent|factures?|loyer|salaires?"
            + "|achat\\w*|achete\\w*|carburant|gasoil|essence|taxi|frais|oxygene|reactifs?"));
        CONCEPTS.put("kydepense", p("depen[cs]\\w*"));
        CONCEPTS.put("kymode", p("wave|orange money|moov money|mobile money|especes|cash|cheque|virement"));
        CONCEPTS.put("kypersonnel", p("comptes?|utilisateur\\w*|personnel|employe\\w*|agent|caissier\\w*|infirmi\\w*|laborantin\\w*|pharmacien\\w*"
            + "|comptable|receptionniste|secretaire|sage femme|kine\\w*|aide soignant\\w*|technicien\\w*|gerant\\w*|gardien\\w*"));
    }

    private Concepts() {}

    /** Le texte suivi de ses marques de concepts (en minuscules sans accents). */
    static String enrichir(String texte) {
        String plat = TexteNormalise.plat(texte);
        StringBuilder sb = new StringBuilder(plat);
        CONCEPTS.forEach((marque, motif) -> {
            Matcher m = motif.matcher(plat);
            int n = 0;
            while (m.find() && n++ < 3) sb.append(' ').append(marque);
        });
        return sb.toString();
    }

    private static Pattern p(String mots) { return Pattern.compile("\\b(" + mots + ")\\b"); }
}
