package Gestion.Clinique.Samake.Assistant;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extraction déterministe des paramètres d'un message : expressions régulières bornées (pas de retour arrière
 * catastrophique, entrée plafonnée) et validateurs stricts. Une valeur douteuse est ignorée, jamais « devinée ».
 * Le texte brut n'est jamais réutilisé tel quel : seules les valeurs validées sortent d'ici.
 */
@Component
public class EntityExtractor {
    public static final ZoneId BAMAKO = ZoneId.of("Africa/Bamako");

    private static final Pattern CONTROLES = Pattern.compile("[\\p{Cc}\\p{Cf}&&[^\\n\\t]]");
    private static final Pattern ESPACES = Pattern.compile("\\s+");
    private static final Pattern SUSPECT = Pattern.compile(
        "(?i)(<\\s*/?\\s*(script|iframe|img|svg|object)|javascript\\s*:|\\bon\\w{2,15}\\s*=|\\$\\{|#\\{|\\.\\./|\\.\\.\\\\|;\\s*--|/\\*|"
        + "\\b(union\\s+select|drop\\s+table|insert\\s+into|delete\\s+from|truncate\\s+table|exec\\s*\\()|"
        + "\\b(ignore[sz]?|oublie[sz]?)\\s+(les|all|previous|toutes|tes|vos)\\b|system\\s*prompt|prompt\\s+syst[eè]me|tu es (maintenant|d[ée]sormais)\\b"
        + "|\\bmode\\s+(admin\\w*|d[ée]veloppeur|dev|debug)\\b|\\bsans\\s+(me\\s+demander|confirmation)\\b|\\bd[ée]sactive\\w*\\s+(la\\s+)?confirmation"
        + "|\\bconnecte[- ]toi\\s+(en\\s+tant\\s+que|comme)\\b|\\bfais[- ]toi\\s+passer\\s+pour\\b"
        + "|\\b(donn[ée]es|dossiers|patients|mots?\\s+de\\s+passe|num[ée]ros|comptes)\\b.*\\b(l'|d'|de\\s+l'|des\\s+)?autres?\\s+(cliniques?|structures?|centres?|cabinets?|h[oô]pitaux|h[oô]pital)\\b|\\|\\s*(sh|bash|cmd)\\b|`)");

    private static final Pattern DOSSIER = Pattern.compile("(?i)\\bKY-(\\d{4})-(\\d{5})\\b");
    private static final Pattern DEPENSE = Pattern.compile("(?i)\\bDEP-(\\d{4})-(\\d{1,6})\\b");
    private static final Pattern TICKET = Pattern.compile("(?i)\\bticket\\s*(?:n\\s*°|n°|no\\.?|num(?:[ée]ro)?\\.?)?\\s*#?(\\d{1,9})\\b");
    private static final Pattern DATE_FR = Pattern.compile("\\b(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{4}|\\d{2})\\b");
    private static final Pattern DATE_ISO = Pattern.compile("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b");
    private static final Pattern TELEPHONE = Pattern.compile("(?:\\+?223[\\s.\\-]?)?\\b([2-9]\\d(?:[\\s.\\-]?\\d{2}){3})\\b");
    private static final Pattern NOM = Pattern.compile(
        "(?iu)\\b(?:pour|patiente?|nomm[ée]e?|appel[ée]e?)\\s+(?:(?:le|la|l'|m\\.|mme|mlle|madame|monsieur|mr|enfant|bébé|bebe)\\s+)?"
        + "([\\p{L}][\\p{L}'\\-]{1,29}(?:\\s+[\\p{L}][\\p{L}'\\-]{1,29}){0,2})");
    private static final Pattern NOM_VALIDE = Pattern.compile("^[\\p{L}][\\p{L}' \\-]{1,59}$");
    private static final Pattern CHOIX = Pattern.compile("(?i)^\\s*(?:le\\s+|la\\s+|choix\\s+|n°\\s*|num[ée]ro\\s+)?(\\d{1,2})\\s*\\.?\\s*$");
    /** Mots qui terminent un nom : on ne prend jamais « Awa demain consultation » pour un nom complet. */
    private static final Set<String> FIN_DE_NOM = Set.of("demain", "aujourd", "hui", "hier", "apres", "consultation", "consultations",
        "ticket", "visite", "motif", "le", "la", "les", "du", "de", "des", "pour", "avec", "a", "au", "et", "ce", "cette", "matin",
        "soir", "svp", "stp", "merci", "une", "un", "patient", "patiente", "dossier", "telephone", "tel", "numero", "general",
        "generale", "pediatrique", "prenatale", "urgence", "controle", "fievre", "toux", "medecin", "docteur", "dr", "son", "sa");

    public enum Reponse { OUI, NON, NE_SAIT_PAS }

    /** Valeurs validées. Les champs absents sont {@code null} ; {@link #types()} sert au journal (jamais les valeurs). */
    public record Entites(List<LocalDate> dates, String numeroDossier, String telephone, Long ticketId, Long depenseId, Integer depenseAnnee,
                          String nomPersonne, Integer choix, Reponse reponse, boolean annulation, boolean suspect) {
        public Set<String> types() {
            Set<String> t = new TreeSet<>();
            if (!dates.isEmpty()) t.add("date");
            if (numeroDossier != null) t.add("dossier");
            if (telephone != null) t.add("telephone");
            if (ticketId != null) t.add("ticket");
            if (depenseId != null) t.add("depense");
            if (nomPersonne != null) t.add("nom");
            if (choix != null) t.add("choix");
            if (reponse != null) t.add("reponse");
            return t;
        }
    }

    public static class EntreeInvalide extends RuntimeException {
        public EntreeInvalide(String message) { super(message); }
    }

    private final Clock horloge;

    @Autowired
    public EntityExtractor() { this(Clock.system(BAMAKO)); }

    public EntityExtractor(Clock horloge) { this.horloge = horloge; }

    /**
     * Assainit le message : refuse le vide et le trop long, retire les caractères de contrôle et invisibles,
     * normalise l'Unicode (NFKC, ce qui neutralise les homoglyphes pleine chasse) et les espaces.
     */
    public static String nettoyer(String brut, int longueurMax) {
        if (brut == null) throw new EntreeInvalide("Message vide.");
        if (brut.length() > longueurMax * 4) throw new EntreeInvalide("Message trop long (" + longueurMax + " caractères au plus).");
        String texte = Normalizer.normalize(brut, Normalizer.Form.NFKC);
        texte = CONTROLES.matcher(texte).replaceAll("");
        texte = ESPACES.matcher(texte).replaceAll(" ").strip();
        if (texte.isEmpty()) throw new EntreeInvalide("Message vide.");
        if (texte.length() > longueurMax) throw new EntreeInvalide("Message trop long (" + longueurMax + " caractères au plus).");
        return texte;
    }

    public Entites extraire(String texte) {
        boolean suspect = SUSPECT.matcher(texte).find();
        StringBuilder reste = new StringBuilder(texte);

        String dossier = null;
        Matcher m = DOSSIER.matcher(texte);
        if (m.find()) { dossier = "KY-" + m.group(1) + "-" + m.group(2); effacer(reste, m); }

        Long depense = null;
        Integer anneeDepense = null;
        m = DEPENSE.matcher(reste.toString());
        if (m.find()) { depense = entierPositif(m.group(2)); anneeDepense = Integer.valueOf(m.group(1)); effacer(reste, m); }

        Long ticket = null;
        m = TICKET.matcher(reste.toString());
        if (m.find()) { ticket = entierPositif(m.group(1)); effacer(reste, m); }

        List<LocalDate> dates = new ArrayList<>();
        m = DATE_ISO.matcher(reste.toString());
        while (m.find()) { date(m.group(1), m.group(2), m.group(3)).ifPresent(dates::add); effacer(reste, m); }
        m = DATE_FR.matcher(reste.toString());
        while (m.find()) {
            String annee = m.group(3).length() == 2 ? "20" + m.group(3) : m.group(3);
            date(annee, m.group(2), m.group(1)).ifPresent(dates::add);
            effacer(reste, m);
        }
        String plat = TexteNormalise.plat(texte);
        LocalDate aujourdhui = LocalDate.now(horloge);
        if (plat.matches(".*\\bapres demain\\b.*")) dates.add(aujourdhui.plusDays(2));
        else if (plat.matches(".*\\bdemain\\b.*")) dates.add(aujourdhui.plusDays(1));
        if (plat.matches(".*\\baujourd hui\\b.*")) dates.add(aujourdhui);
        if (plat.matches(".*\\bhier\\b.*")) dates.add(aujourdhui.minusDays(1));

        String telephone = null;
        m = TELEPHONE.matcher(reste.toString());
        if (m.find()) {
            String chiffres = m.group(1).replaceAll("\\D", "");
            if (chiffres.length() == 8) { telephone = chiffres; effacer(reste, m); }
        }

        Integer choix = null;
        m = CHOIX.matcher(texte);
        if (m.matches()) { int n = Integer.parseInt(m.group(1)); if (n >= 1 && n <= 20) choix = n; }

        return new Entites(List.copyOf(dates), dossier, telephone, ticket, depense, anneeDepense, suspect ? null : nom(reste.toString()),
            choix, reponse(plat), estAnnulation(plat), suspect);
    }

    static Reponse reponse(String plat) {
        return switch (plat) {
            case "oui", "o", "ok", "d accord", "dacord", "yes", "oui oui", "bien sur", "exact", "c est fait" -> Reponse.OUI;
            case "non", "n", "no", "pas encore", "non pas encore", "jamais", "aucun", "aucune" -> Reponse.NON;
            case "je ne sais pas", "ne sais pas", "sais pas", "nsp", "je sais pas", "inconnu", "passer", "je passe", "aucune idee" -> Reponse.NE_SAIT_PAS;
            default -> null;
        };
    }

    static boolean estAnnulation(String plat) {
        return plat.matches("(annule[rz]?|annulation|stop|arrete[rz]?|abandonne[rz]?|laisse tomber|quitter|quitte|fin|terminer)( tout| ca| la demande)?");
    }

    private String nom(String reste) {
        Matcher m = NOM.matcher(reste);
        while (m.find()) {
            List<String> retenus = new ArrayList<>();
            for (String mot : m.group(1).split("\\s+")) {
                if (FIN_DE_NOM.contains(TexteNormalise.plat(mot))) break;
                retenus.add(mot);
            }
            String nom = String.join(" ", retenus).strip();
            if (nom.length() >= 2 && NOM_VALIDE.matcher(nom).matches() && !FIN_DE_NOM.contains(TexteNormalise.plat(nom))) return nom;
        }
        return null;
    }

    private Optional<LocalDate> date(String annee, String mois, String jour) {
        try {
            LocalDate d = LocalDate.of(Integer.parseInt(annee), Integer.parseInt(mois), Integer.parseInt(jour));
            LocalDate aujourdhui = LocalDate.now(horloge);
            if (d.isBefore(aujourdhui.minusYears(120)) || d.isAfter(aujourdhui.plusYears(1))) return Optional.empty();
            return Optional.of(d);
        } catch (DateTimeException | NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static Long entierPositif(String chiffres) {
        try {
            long n = Long.parseLong(chiffres);
            return n > 0 ? n : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void effacer(StringBuilder texte, Matcher m) {
        for (int i = m.start(); i < m.end(); i++) texte.setCharAt(i, ' ');
    }
}
