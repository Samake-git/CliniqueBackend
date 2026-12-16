package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;
import Gestion.Clinique.Samake.Depense.DepenseService;
import Gestion.Clinique.Samake.Depense.DepenseService.DemandeDepense;
import Gestion.Clinique.Samake.Depense.DepenseService.VueCategorie;
import Gestion.Clinique.Samake.Depense.DepenseService.VueDepense;
import Gestion.Clinique.Samake.Model.Utilisateur;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Saisie d'une dépense : montant → catégorie → objet → confirmation → {@link DepenseService#creer}.
 * Tout ce qui est donné d'un coup est repris (« dépense de 25 000 F pour le gasoil du groupe »). Mêmes règles que l'écran
 * Dépenses : sous le seuil de la direction elle est validée d'office, sinon elle attend la validation.
 */
@Component
@RequiredArgsConstructor
public class ParcoursDepense implements Parcours {
    static final String PERMISSION = "DEPENSES.CREATE";
    private static final int PROPOSITIONS_MAX = 12;

    /** Mots du quotidien → mots des catégories (« gasoil » est rangé sous « Carburant… »). */
    static final Map<String, String> SYNONYMES = Map.ofEntries(
        Map.entry("gasoil", "carburant"), Map.entry("gazoil", "carburant"), Map.entry("essence", "carburant"),
        Map.entry("groupe", "carburant"), Map.entry("courant", "electricite"), Map.entry("edm", "electricite"),
        Map.entry("lumiere", "electricite"), Map.entry("somagep", "eau"), Map.entry("salaire", "salaires"), Map.entry("paie", "salaires"),
        Map.entry("prime", "salaires"), Map.entry("inps", "sociales"), Map.entry("credit", "telephone"), Map.entry("orange", "telephone"),
        Map.entry("moov", "telephone"), Map.entry("wifi", "internet"), Map.entry("ramette", "fournitures"), Map.entry("papier", "fournitures"),
        Map.entry("stylo", "fournitures"), Map.entry("cahier", "fournitures"), Map.entry("encre", "fournitures"), Map.entry("savon", "entretien"),
        Map.entry("javel", "entretien"), Map.entry("detergent", "entretien"), Map.entry("menage", "entretien"), Map.entry("gants", "consommables"),
        Map.entry("seringue", "consommables"), Map.entry("seringues", "consommables"), Map.entry("compresse", "consommables"),
        Map.entry("compresses", "consommables"), Map.entry("coton", "consommables"), Map.entry("plombier", "reparations"),
        Map.entry("peinture", "reparations"), Map.entry("reparation", "reparations"), Map.entry("macon", "reparations"),
        Map.entry("gardien", "gardiennage"), Map.entry("vigile", "gardiennage"), Map.entry("taxi", "transport"),
        Map.entry("moto", "transport"), Map.entry("deplacement", "transport"), Map.entry("repas", "alimentation"),
        Map.entry("nourriture", "alimentation"), Map.entry("medicament", "medicaments"), Map.entry("reactif", "reactifs"),
        Map.entry("impot", "impots"), Map.entry("taxe", "impots"), Map.entry("patente", "impots"), Map.entry("loyer", "loyer"),
        Map.entry("location", "loyer"), Map.entry("banque", "bancaires"), Map.entry("comptable", "honoraires"),
        Map.entry("avocat", "honoraires"), Map.entry("logiciel", "logiciels"), Map.entry("formation", "formation"),
        Map.entry("oxygene", "oxygene"), Map.entry("blanchisserie", "linge"), Map.entry("draps", "linge"), Map.entry("dechets", "dechets"));
    private static final Pattern OBJET = Pattern.compile("(?iu)\\b(?:pour|objet\\s*:?)\\s+(?:l'|le\\s+|la\\s+|les\\s+|un\\s+|une\\s+|des\\s+|du\\s+)?"
        + "(?:achat\\s+(?:de|d'|du|des)\\s*|acheter\\s+|payer\\s+|paiement\\s+(?:de|du|des)\\s+)?([\\p{L}][\\p{L}0-9'’ \\-]{2,120})");

    private final DepenseService depenses;

    @Override public Intention intention() { return Intention.CREATE_DEPENSE; }

    @Override public boolean autorise(Contexte u) { return u.peut(null, PERMISSION); }

    @Override public boolean sensible() { return true; }

    @Override
    public Reponse avancer(Session s, String texte, Entites e, Contexte u) {
        if (texte != null && !(e != null && e.suspect())) lire(s, texte, e);
        s.attente = null;
        if (s.valeur("montant") == null) {
            s.attente = "montant";
            return Reponse.simple(Etat.QUESTION, intention(), "Quel est le montant de la dépense, en FCFA ?");
        }
        if (s.valeur("categorieId") == null) {
            List<VueCategorie> toutes = depenses.categories().stream().filter(VueCategorie::actif).toList();
            List<VueCategorie> trouvees = chercherCategories(toutes, s.valeur("indices"));
            if (trouvees.size() == 1) retenir(s, trouvees.get(0));
            else {
                List<VueCategorie> proposees = trouvees.isEmpty() ? toutes : trouvees;
                s.options = proposees.stream().limit(PROPOSITIONS_MAX).map(c -> new Option(c.libelle(), c)).toList();
                s.champChoix = "categorie";
                s.etape = Etape.CHOIX;
                s.attente = "categorie";
                String debut = trouvees.isEmpty() ? "Dans quelle catégorie ranger cette dépense ?" : "Plusieurs catégories conviennent. Laquelle ?";
                if (trouvees.isEmpty() && toutes.size() > PROPOSITIONS_MAX) debut += " Vous pouvez aussi écrire un mot (ex. « carburant », « salaires »).";
                return new Reponse(Etat.CHOIX, intention(), null, debut, s.vues(), null, Map.of(), null);
            }
        }
        if (s.valeur("libelle") == null) {
            s.attente = "libelle";
            return Reponse.simple(Etat.QUESTION, intention(), "Quel est l'objet de la dépense ? (ex. « Gasoil du groupe électrogène, semaine 2 »)");
        }
        return confirmation(s);
    }

    @Override
    public Reponse choisir(Session s, Option choisie, Contexte u) {
        if ("categorie".equals(s.champChoix) && choisie.valeur() instanceof VueCategorie c) retenir(s, c);
        s.champChoix = null;
        s.options = List.of();
        s.etape = Etape.COLLECTE;
        s.attente = null;
        return avancer(s, null, null, u);
    }

    @Override
    public Reponse executer(Session s, Contexte u) {
        if (!(SecurityContextHolder.getContext().getAuthentication().getPrincipal() instanceof Utilisateur auteur))
            return Reponse.simple(Etat.REFUSE, intention(), "Session invalide.");
        LocalDate date = s.valeur("date") == null ? null : LocalDate.parse(s.valeur("date"));
        try {
            VueDepense d = depenses.creer(new DemandeDepense(date, s.valeur("categorieId"), null, null, s.valeur("libelle"),
                s.valeur("montant"), "GENERAL", null, "Saisie avec l'assistant"), auteur);
            String suite = switch (d.statut()) {
                case VALIDEE -> " Elle est sous le seuil de la direction : validée d'office, elle part au paiement.";
                case A_VALIDER -> " Elle attend maintenant la validation de la direction.";
                default -> "";
            };
            Map<String, Object> resultat = new LinkedHashMap<>();
            resultat.put("depense", d.numero());
            resultat.put("depenseId", d.id());
            resultat.put("statut", d.statut().name());
            return new Reponse(Etat.TERMINE, intention(), null, "Dépense " + d.numero() + " enregistrée (" + d.montant() + " FCFA)." + suite
                + " Pensez à joindre la facture depuis l'écran Dépenses.", List.of(), null, resultat, "/depenses?depense=" + d.id());
        } catch (ResponseStatusException ex) {
            return Reponse.simple(Etat.REFUSE, intention(), ex.getReason() == null ? "Dépense refusée." : ex.getReason());
        }
    }

    private void lire(Session s, String texte, Entites e) {
        String attente = s.attente;
        if (s.valeur("montant") == null && !"libelle".equals(attente)) {
            Long m = Saisies.montant(texte);
            if (m != null && m > 0) s.valeurs.put("montant", m);
        }
        if (e != null && !e.dates().isEmpty() && !e.dates().get(0).isAfter(LocalDate.now(EntityExtractor.BAMAKO)))
            s.valeurs.put("date", e.dates().get(0).toString());
        // Les mots du message servent d'indices pour la catégorie (cumulés : « dépense » puis « pour le gasoil »).
        String indices = Objects.toString(s.valeur("indices"), "") + " " + texte;
        s.valeurs.put("indices", indices.length() > 600 ? indices.substring(indices.length() - 600) : indices);
        if (s.valeur("libelle") == null) {
            String libelle = "libelle".equals(attente) ? propre(texte) : objet(texte);
            if (libelle != null) s.valeurs.put("libelle", libelle);
        }
    }

    /** Catégories dont un mot (ou son synonyme courant) apparaît dans la demande, les plus proches d'abord. */
    static List<VueCategorie> chercherCategories(List<VueCategorie> categories, String indices) {
        if (indices == null || indices.isBlank()) return List.of();
        Set<String> mots = new HashSet<>();
        for (String mot : TexteNormalise.plat(indices).split(" ")) {
            if (mot.length() < 3) continue;
            mots.add(TexteNormalise.racine(mot));
            String syn = SYNONYMES.get(mot);
            if (syn != null) mots.add(TexteNormalise.racine(syn));
        }
        mots.removeAll(Set.of("depens", "depense", "cre", "cree", "creer", "ajout", "ajoute", "enregistr", "saisi", "saisir", "achat",
            "pour", "franc", "fcfa", "montant", "nouvel", "nouvelle", "faire", "fai"));
        Map<VueCategorie, Integer> scores = new LinkedHashMap<>();
        for (VueCategorie c : categories) {
            int n = 0;
            for (String m : TexteNormalise.mots(c.libelle())) if (m.length() >= 3 && mots.contains(m)) n++;
            if (n > 0) scores.put(c, n);
        }
        int max = scores.values().stream().max(Integer::compare).orElse(0);
        return scores.entrySet().stream().filter(x -> x.getValue() == max).map(Map.Entry::getKey).toList();
    }

    static String objet(String texte) {
        Matcher m = OBJET.matcher(texte);
        if (!m.find()) return null;
        String brut = m.group(1).replaceAll("(?i)\\s*(?:de\\s+|à\\s+|a\\s+)?\\d[\\d  .]*\\s*(?:f|fcfa|francs?|cfa)?\\b.*$", "");
        return propre(brut);
    }

    private static String propre(String brut) {
        if (brut == null) return null;
        String t = brut.strip().replaceAll("\\s+", " ").replaceAll("[.!?]+$", "");
        if (t.length() < 3 || t.length() > 200 || !t.matches("[\\p{L}0-9'’ ,.\\-/()]+")) return null;
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static void retenir(Session s, VueCategorie c) {
        s.valeurs.put("categorieId", c.id());
        s.valeurs.put("categorie", c.libelle());
    }

    private Reponse confirmation(Session s) {
        s.etape = Etape.CONFIRMATION;
        s.jeton = Jetons.nouveau();
        Map<String, Object> resume = new LinkedHashMap<>();
        resume.put("objet", s.valeur("libelle"));
        resume.put("catégorie", s.valeur("categorie"));
        resume.put("montant", s.valeur("montant"));
        resume.put("date", s.valeur("date") == null ? "aujourd'hui" : s.valeur("date"));
        long seuil = depenses.parametres().seuilValidation();
        String message = "Enregistrer cette dépense de " + s.valeur("montant") + " FCFA ?";
        if (seuil > 0) message += (s.<Long>valeur("montant") <= seuil ? " Elle sera validée d'office (seuil : " : " Elle devra être validée par la direction (seuil : ")
            + seuil + " FCFA).";
        return new Reponse(Etat.CONFIRMATION, intention(), null, message, List.of(), s.jeton, resume, null);
    }
}
