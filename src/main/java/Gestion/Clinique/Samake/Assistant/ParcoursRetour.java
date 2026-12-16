package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Retour.RetourService;
import Gestion.Clinique.Samake.Retour.RetourStructure.Type;
import Gestion.Clinique.Samake.Retour.RetourStructure.Urgence;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Envoi d'un retour à Keneyaso par la conversation (« la caisse n'imprime plus le reçu », « ce serait bien d'avoir… ») :
 * type, partie de l'application et urgence sont devinés ; la description est demandée si elle manque ; confirmation.
 */
@Component
@RequiredArgsConstructor
public class ParcoursRetour implements Parcours {
    private static final Pattern PROBLEME = Pattern.compile("\\b(probleme|souci|bug\\w*|beug\\w*|plant\\w*|erreur|panne|bloqu\\w*|lent\\w*|marche pas|fonctionne pas"
        + "|repond pas|ne (marche|fonctionne|repond|s affiche|s ouvre|imprime)|impossible|reclamation)\\b");
    private static final Pattern IDEE = Pattern.compile("\\b(idee|amelior\\w*|suggest\\w*|propos\\w*|ce serait bien|il faudrait|souhait\\w*|ajouter une fonction)\\b");
    private static final Pattern URGENT = Pattern.compile("\\b(bloqu\\w*|urgent\\w*|impossible de travailler|on ne peut plus|plus rien ne marche|tout est arrete)\\b");
    /** Ce qui suit « signale que », « : », « problème : »… est la description. */
    private static final Pattern APRES_DEMANDE = Pattern.compile("(?iu)^.*?(?:signal\\w*(?:\\s+(?:a|à)\\s+keneyaso)?\\s+(?:que|qu'|un problème|un probleme|une idée|une idee)?"
        + "|(?:probl[eè]me|souci|id[ée]e|suggestion|remarque|r[ée]clamation)\\s*(?::|avec|sur|de|pour)?|:)\\s*(.{10,})$");
    private static final Map<String, Pattern> MODULES = new LinkedHashMap<>();
    static {
        MODULES.put("Caisse", p("caisse\\w*|recus?|encaiss\\w*|paiement"));
        MODULES.put("Laboratoire", p("labo\\w*|analyse\\w*|resultats?|prelevement\\w*|etiquette\\w*"));
        MODULES.put("Pharmacie", p("pharmacie|medicament\\w*|stock"));
        MODULES.put("Accueil et tickets", p("tickets?|accueil|triage"));
        MODULES.put("Consultations", p("consultation\\w*|diagnostic"));
        MODULES.put("Prescriptions", p("ordonnance\\w*|prescription\\w*"));
        MODULES.put("Rendez-vous", p("rendez vous|rdv|planning"));
        MODULES.put("Hospitalisation", p("hospitalis\\w*|lits?"));
        MODULES.put("Soins infirmiers", p("soins?|temperature"));
        MODULES.put("Maternité", p("maternite|grossesse\\w*|cpn|accouchement\\w*"));
        MODULES.put("Rééducation", p("kine\\w*|reeducation"));
        MODULES.put("Assurances", p("assurance\\w*|amo|tiers payant"));
        MODULES.put("Dépenses", p("depen[cs]\\w*|fournisseur\\w*|budget"));
        MODULES.put("Personnel et droits", p("personnel|utilisateur\\w*|droits?|mot de passe|connexion|compte"));
        MODULES.put("Abonnement", p("abonnement|facture keneyaso"));
        MODULES.put("Assistant", p("assistant|ia|intelligence"));
        MODULES.put("Application mobile", p("mobile|telephone|portail patient"));
        MODULES.put("Impression", p("impri\\w*|pdf|imprimante"));
        MODULES.put("Patients", p("patients?|dossiers?"));
        MODULES.put("Lenteur ou panne", p("lent\\w*|panne|plant\\w*|charge pas|chargement"));
    }

    private final RetourService retours;

    @Override public Intention intention() { return Intention.REPORT_FEEDBACK; }

    /** Tout le personnel peut écrire à Keneyaso. */
    @Override public boolean autorise(Contexte u) { return true; }

    @Override public boolean sensible() { return true; }

    @Override
    public Reponse avancer(Session s, String texte, Entites e, Contexte u) {
        if (texte != null && !(e != null && e.suspect())) lire(s, texte);
        s.attente = null;
        if (s.valeur("description") == null) {
            s.attente = "description";
            return Reponse.simple(Etat.QUESTION, intention(), "Indiquez l'écran, l'action et le problème. Retirez les noms de patients, "
                + "les données médicales et les mots de passe avant l'envoi.");
        }
        s.etape = Etape.CONFIRMATION;
        s.jeton = Jetons.nouveau();
        Map<String, Object> resume = new LinkedHashMap<>();
        resume.put("type", switch (s.<Type>valeur("type")) {
            case PROBLEME -> "Problème"; case AMELIORATION -> "Amélioration"; case QUESTION -> "Question"; default -> "Autre"; });
        resume.put("partie", s.valeur("module"));
        resume.put("urgence", s.<Urgence>valeur("urgence") == Urgence.BLOQUANT ? "Bloquant" : "Normale");
        resume.put("description", s.valeur("description"));
        return new Reponse(Etat.CONFIRMATION, intention(), null, "Vérifiez que la description ne contient aucun nom de patient ni de donnée "
            + "médicale avant de l'envoyer à Keneyaso.", List.of(), s.jeton, resume, null);
    }

    @Override
    public Reponse choisir(Session s, Option choisie, Contexte u) { return avancer(s, null, null, u); }

    @Override
    public Reponse executer(Session s, Contexte u) {
        if (!(SecurityContextHolder.getContext().getAuthentication().getPrincipal() instanceof Utilisateur auteur))
            return Reponse.simple(Etat.REFUSE, intention(), "Session invalide.");
        String description = s.valeur("description");
        try {
            RetourService.Vue v = retours.deposer(new RetourService.Demande(s.valeur("type"), s.valeur("module"), titre(description), description,
                s.valeur("urgence"), "/assistant"), auteur);
            return new Reponse(Etat.TERMINE, intention(), null, "Merci. Votre retour nº " + v.id() + " est transmis à l'équipe Keneyaso. "
                + "Vous verrez sa réponse dans « Signaler un problème ou une idée ».", List.of(), null, Map.of("retour", v.id()), "/retours");
        } catch (ResponseStatusException ex) {
            return Reponse.simple(Etat.REFUSE, intention(), ex.getReason() == null ? "Retour refusé." : ex.getReason());
        }
    }

    private void lire(Session s, String texte) {
        String plat = TexteNormalise.plat(texte);
        String historique = Objects.toString(s.valeur("historique"), "") + " " + plat;
        s.valeurs.put("historique", historique);
        if (s.valeur("type") == null || "description".equals(s.attente)) {
            Type type = IDEE.matcher(historique).find() && !PROBLEME.matcher(historique).find() ? Type.AMELIORATION
                : PROBLEME.matcher(historique).find() ? Type.PROBLEME : historique.contains("question") ? Type.QUESTION : Type.AUTRE;
            s.valeurs.put("type", type);
        }
        String module = "Général";
        for (var m : MODULES.entrySet()) if (m.getValue().matcher(historique).find()) { module = m.getKey(); break; }
        s.valeurs.put("module", module);
        s.valeurs.put("urgence", URGENT.matcher(historique).find() ? Urgence.BLOQUANT : Urgence.NORMALE);
        if (s.valeur("description") == null) {
            String description = null;
            if ("description".equals(s.attente)) description = texte.strip();
            else {
                Matcher m = APRES_DEMANDE.matcher(texte.strip());
                if (m.matches()) description = m.group(1).strip();
                else if (PROBLEME.matcher(plat).find() && plat.split(" ").length >= 5) description = texte.strip();
            }
            if (description != null && description.length() >= 10 && description.length() <= 3000 && parlant(description))
                s.valeurs.put("description", RetourService.masquerIdentifiants(
                    Character.toUpperCase(description.charAt(0)) + description.substring(1)));
        }
    }

    /** « je veux signaler un problème » n'est pas une description : il faut au moins trois mots qui disent quelque chose. */
    static boolean parlant(String description) {
        return Arrays.stream(TexteNormalise.plat(description).split(" ")).filter(m -> m.length() > 1 && !DEMANDE.matcher(m).matches()).count() >= 3;
    }

    private static final Pattern DEMANDE = Pattern.compile("je|j|veux|voudrais|aimerais|signal\\w*|un|une|des|le|la|les|probleme|souci|idee|suggestion|"
        + "reclamation|remarque|amelioration|faire|envoyer|keneyaso|ai|avoir|proposer|dire|que|qu|svp|merci|bonjour|il|y|a|bug|avec|l|application|logiciel");

    /** Titre : la première phrase, coupée à 80 caractères. */
    static String titre(String description) {
        String t = description.split("[.!?\\n]")[0].strip();
        if (t.length() < 5) t = description.strip();
        return t.length() <= 80 ? t : t.substring(0, 77).strip() + "…";
    }

    private static Pattern p(String mots) { return Pattern.compile("\\b(" + mots + ")\\b"); }
}
