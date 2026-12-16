package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;
import Gestion.Clinique.Samake.Model.Departement;
import Gestion.Clinique.Samake.Repository.DepartementRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Création d'un compte du personnel (direction seulement) : rôle → nom → sexe → téléphone → e-mail → département →
 * confirmation. Tout ce qui est donné d'un coup est repris (« crée un compte caissière pour Awa Traoré, 76 12 34 56 »).
 * Chaque rôle est expliqué au moment du choix ; des droits en plus peuvent être demandés (« qui peut aussi voir les dépenses »).
 */
@Component
@RequiredArgsConstructor
public class ParcoursPersonnel implements Parcours {

    /** Rôle proposé : ce qu'il permet de faire, mots qui le désignent, département habituel. */
    record Role(String code, String libelle, String description, Pattern mots, String departement, Pattern departementMots, boolean feminin) {}

    static final List<Role> ROLES = List.of(
        role("CAISSIER", "Caissier / caissière", "encaisse tous les paiements, imprime les reçus, fait le point de caisse et paie les dépenses",
            "caissier\\w*|caisse", "Caisse", "caiss|financ|compta", "caissiere"),
        role("RECEPTIONNISTE", "Réceptionniste (accueil)", "accueille les patients, crée les tickets et les dossiers, encaisse à l'accueil",
            "receptionn\\w*|secretaire\\w*|accueil|hotesse\\w*|standardiste\\w*", "Accueil", "accueil|reception|secretar", "hotesse|secretaire"),
        role("MEDECIN", "Médecin", "consulte, prescrit, demande des analyses, hospitalise et suit les dossiers médicaux",
            "medecin\\w*|docteur\\w*|dr|generaliste|pediatre|gynecologue|chirurgien\\w*", "Consultations", "consult|medec|medic", "doctoresse"),
        role("INFIRMIER", "Infirmier / infirmière", "prend les constantes, fait les soins et suit les malades hospitalisés",
            "infirmi\\w*|aide soignant\\w*", "Soins", "soin|infirm|hospital", "infirmiere|soignante"),
        role("SAGE_FEMME", "Sage-femme", "suit les grossesses (CPN), les accouchements et la planification familiale",
            "sage femme\\w*|sagefemme\\w*|maieuticien\\w*", "Maternité", "matern|gyne|obstet", "sage femme"),
        role("LABORANTIN", "Laborantin / technicien de laboratoire", "reçoit les demandes d'analyses et saisit les résultats",
            "laborantin\\w*|technicien\\w* (de |du )?labo\\w*|biologiste\\w*|labo", "Laboratoire", "labo|biolog", "laborantine"),
        role("PHARMACIEN", "Pharmacien / gérant de pharmacie", "gère le stock de médicaments et délivre les ordonnances",
            "pharmacien\\w*|pharmacie|vendeu\\w* (en |de )?pharmacie", "Pharmacie", "pharma", "pharmacienne"),
        role("KINESITHERAPEUTE", "Kinésithérapeute", "fait les bilans et les séances de rééducation",
            "kine\\w*|physio\\w*|reeducat\\w*", "Rééducation", "reeduc|kine|physio", ""),
        role("COMPTABLE", "Comptable", "suit la caisse, saisit et paie les dépenses, prépare les comptes",
            "comptable\\w*|comptabilite", "Comptabilité", "compta|financ", ""),
        role("ADMIN", "Administrateur (direction)", "accès complet : personnel, droits, abonnement, validation des dépenses",
            "administrateur\\w*|administratrice|directeur\\w*|directrice|admin", "Direction", "direct|admin", "administratrice|directrice"));

    /** Droits ajoutables en plus de ceux du rôle, par mots du quotidien. */
    private static final Map<Pattern, List<String>> DROITS = new LinkedHashMap<>();
    static {
        DROITS.put(p("valid\\w* (les )?depen\\w*"), List.of("DEPENSES.READ", "DEPENSES.VALIDER"));
        DROITS.put(p("depen\\w*"), List.of("DEPENSES.READ", "DEPENSES.CREATE"));
        DROITS.put(p("caisse|encaiss\\w*"), List.of("CAISSE.READ", "CAISSE.CREATE"));
        DROITS.put(p("labo\\w*|analyse\\w*"), List.of("LABORATOIRE.READ"));
        DROITS.put(p("pharmacie|medicament\\w*|stock"), List.of("PHARMACIE.READ"));
        DROITS.put(p("rendez vous|rdv|planning"), List.of("RENDEZ_VOUS.READ", "RENDEZ_VOUS.CREATE"));
        DROITS.put(p("patients?|dossiers?"), List.of("PATIENTS.READ", "PATIENTS.CREATE"));
        DROITS.put(p("hospitalis\\w*|lits?"), List.of("HOSPITALISATION.READ"));
        DROITS.put(p("assurances?|tiers payant"), List.of("ASSURANCES.READ"));
        DROITS.put(p("maternite|cpn|accouchement\\w*"), List.of("MATERNITE.READ"));
        DROITS.put(p("soins"), List.of("SOINS.READ"));
        DROITS.put(p("tickets?|accueil"), List.of("ACCUEIL.READ", "ACCUEIL.CREATE"));
    }
    private static final Pattern EN_PLUS = p("(peut|pourra|puisse|doit|devra) (aussi|egalement)|en plus|aussi (le |les |l )?(droit|acces)"
        + "|avec (le |les |l )?(droit|acces)|acces (a|au|aux)|droits? (sur|de|du|des|a|aux)");
    private static final Pattern TELEPHONE = Pattern.compile("(?<![\\d])(?:\\+?223[ .]?)?([5-9]\\d(?:[ .-]?\\d{2}){3})(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+");
    private static final Pattern AUCUN = p("^(aucun\\w*|non|pas (de |d )?\\w*|rien|sans|il n en a pas|elle n en a pas|n en a pas|je ne sais pas|je sais pas|pas encore)\\b");
    private static final Pattern MARQUE_NOM = Pattern.compile("(?iu)(?:\\bpour\\b|\\bnomm[ée]e?\\b|\\bappel[ée]e?\\b|s'appelle|s’appelle|\\bnom\\s*:|\\bnom\\s+(?:est|c'est)"
        + "|\\bmonsieur\\b|\\bmadame\\b|\\bmme\\b|\\bmr\\b|\\bmlle\\b|\\bdr\\b|\\bdocteur\\b|\\bc'est\\b|\\bpersonne\\s*:|\\bagent\\s*:)");
    /** Mots qui ne font jamais partie d'un nom de personne ici. */
    private static final Set<String> PAS_UN_NOM = Set.copyOf(List.of("compte", "comptes", "personnel", "utilisateur", "agent", "employe", "employee",
        "role", "telephone", "tel", "numero", "email", "mail", "adresse", "avec", "et", "qui", "son", "sa", "ses", "le", "la", "les", "l", "un", "une",
        "de", "du", "des", "d", "pour", "au", "aux", "a", "en", "est", "c", "s", "il", "elle", "nom", "prenom", "nomme", "nommee", "appele",
        "appelee", "appelle", "monsieur", "madame", "mme", "mr", "mlle", "dr", "docteur", "homme", "femme", "sexe", "masculin", "feminin",
        "svp", "stp", "merci", "nouveau", "nouvelle", "nouvel", "creer", "cree", "ajoute", "ajouter", "enregistre", "enregistrer", "fais", "faire",
        "moi", "lui", "aussi", "peut", "droit", "droits", "acces", "service", "departement", "specialite", "infos", "informations", "voici",
        "suivantes", "suivants", "oui", "non", "je", "veux", "voudrais", "mon", "ma", "notre", "nos"));
    private static final Pattern PRENOM_ETIQUETTE = Pattern.compile("(?iu)\\bpr[ée]noms?\\s*(?::|est|c'est)?\\s*([\\p{L}][\\p{L}'’\\-]+)");
    private static final Pattern NOM_ETIQUETTE = Pattern.compile("(?iu)\\bnom(?: de famille)?\\s*(?::|est|c'est)?\\s*([\\p{L}][\\p{L}'’\\-]+)");
    private static final Pattern MOT_NOM = Pattern.compile("^[\\p{L}][\\p{L}'’\\-]{0,29}$");

    private final CreationPersonnel creation;
    private final DepartementRepository departements;

    @Override public Intention intention() { return Intention.CREATE_STAFF; }

    /** Écran « Personnel » réservé à la direction (/api/admin/** = rôle ADMIN). */
    @Override public boolean autorise(Contexte u) { return u.admin(); }

    @Override public boolean sensible() { return true; }

    @Override
    public Reponse avancer(Session s, String texte, Entites e, Contexte u) {
        if (texte != null && !(e != null && e.suspect())) lire(s, texte);
        s.attente = null;
        Role role = role(s.valeur("role"));
        if (role == null) {
            s.options = ROLES.stream().map(r -> new Option(r.libelle() + " : " + r.description(), r.code())).toList();
            return choix(s, "role", "Quel rôle aura cette personne ? Chaque rôle donne accès aux écrans de son travail "
                + "(modifiable ensuite dans « Droits d'accès »).");
        }
        if (s.valeur("nom") == null) {
            s.attente = "nom";
            return Reponse.simple(Etat.QUESTION, intention(), "Quel est le prénom et le nom du " + role.libelle().toLowerCase(Locale.ROOT) + " ?");
        }
        if (s.valeur("sexe") == null) {
            s.options = List.of(new Option("Femme", "Femme"), new Option("Homme", "Homme"));
            return choix(s, "sexe", s.valeur("prenom") + " est une femme ou un homme ?");
        }
        if (s.valeur("telephone") == null) {
            s.attente = "telephone";
            return Reponse.simple(Etat.QUESTION, intention(), "Son numéro de téléphone ? (répondez « aucun » s'il n'y en a pas)");
        }
        if (s.valeur("email") == null) {
            s.attente = "email";
            return Reponse.simple(Etat.QUESTION, intention(), "Son adresse e-mail ? Répondez « aucune » s'il n'en a pas : "
                + "la personne se connectera alors avec un identifiant que je vous donnerai.");
        }
        if (s.valeur("departementId") == null && s.valeur("nouveauDepartement") == null) {
            List<Departement> tous = departements.findAll();
            List<Departement> proches = tous.stream().filter(d -> role.departementMots().matcher(TexteNormalise.plat(d.getNom())).find()).toList();
            if (tous.isEmpty()) s.valeurs.put("nouveauDepartement", role.departement());
            else if (proches.size() == 1) retenirDepartement(s, proches.get(0));
            else {
                List<Option> options = new ArrayList<>();
                (proches.isEmpty() ? tous : proches).stream().limit(10).forEach(d -> options.add(new Option(d.getNom(), d)));
                if (proches.isEmpty()) options.add(new Option("Créer le département « " + role.departement() + " »", role.departement()));
                s.options = options;
                return choix(s, "departement", "Dans quel département travaillera-t-il ?");
            }
        }
        return confirmation(s, role);
    }

    @Override
    public Reponse choisir(Session s, Option choisie, Contexte u) {
        switch (Objects.toString(s.champChoix, "")) {
            case "role" -> s.valeurs.put("role", choisie.valeur());
            case "sexe" -> s.valeurs.put("sexe", choisie.valeur());
            case "departement" -> {
                if (choisie.valeur() instanceof Departement d) retenirDepartement(s, d);
                else s.valeurs.put("nouveauDepartement", choisie.valeur());
            }
            default -> { }
        }
        s.champChoix = null;
        s.options = List.of();
        s.etape = Etape.COLLECTE;
        return avancer(s, null, null, u);
    }

    @Override
    public Reponse executer(Session s, Contexte u) {
        Role role = role(s.valeur("role"));
        try {
            CreationPersonnel.Compte c = creation.creer(new CreationPersonnel.Demande(s.valeur("prenom"), s.valeur("nom"), s.valeur("sexe"),
                role.code(), vide(s.valeur("telephone")), vide(s.valeur("email")), s.valeur("departementId"), s.valeur("nouveauDepartement"),
                specialite(s, role), s.valeur("droits")));
            Map<String, Object> resultat = new LinkedHashMap<>();
            resultat.put("utilisateurId", c.utilisateur().getId());
            resultat.put("identifiant", c.identifiant());
            resultat.put("motDePasseProvisoire", c.motDePasse());
            return new Reponse(Etat.TERMINE, intention(), null, "Compte créé pour " + s.valeur("prenom") + " " + s.valeur("nom") + " ("
                + role.libelle() + "). À sa première connexion, la personne devra choisir son propre mot de passe.",
                List.of(), null, resultat, "/utilisateurs");
        } catch (IllegalArgumentException ex) {
            return Reponse.simple(Etat.REFUSE, intention(), ex.getMessage());
        }
    }

    // ---------- Lecture du texte ----------

    private void lire(Session s, String texte) {
        String plat = TexteNormalise.plat(texte);
        String attente = s.attente;
        if (s.valeur("role") == null && !"nom".equals(attente)) {
            for (Role r : ROLES) if (r.mots().matcher(avantDroitsEnPlus(plat)).find()) { s.valeurs.put("role", r.code()); break; }
        }
        Matcher mail = EMAIL.matcher(texte);
        if (mail.find()) s.valeurs.put("email", mail.group());
        else if ("email".equals(attente) && AUCUN.matcher(plat).find()) s.valeurs.put("email", "");
        Matcher tel = TELEPHONE.matcher(texte.replaceAll(EMAIL.pattern(), " "));
        if (tel.find()) s.valeurs.put("telephone", formaterTelephone(tel.group(1)));
        else if ("telephone".equals(attente) && AUCUN.matcher(plat).find()) s.valeurs.put("telephone", "");
        if (s.valeur("sexe") == null) {
            String sexe = Saisies.sexe(texte);
            if (sexe == null && plat.matches(".*\\b(madame|mme|mlle|mademoiselle)\\b.*")) sexe = "Femme";
            if (sexe == null && plat.matches(".*\\b(monsieur|mr)\\b.*")) sexe = "Homme";
            if (sexe == null && plat.matches(".*\\b(caissiere|infirmiere|pharmacienne|laborantine|doctoresse|directrice|administratrice|hotesse|comptable feminine|aide soignante|sage femme)\\b.*"))
                sexe = "Femme";
            if (sexe != null) s.valeurs.put("sexe", sexe);
        }
        if (s.valeur("nom") == null) {
            String[] nom = "nom".equals(attente) ? nom(texte) : nomEtiquete(texte);
            if (nom == null && !"nom".equals(attente)) nom = nomApresMarque(texte);
            if (nom != null) {
                s.valeurs.put("prenom", nom[0]);
                s.valeurs.put("nom", nom[1]);
            }
        }
        if (s.valeur("specialite") == null) {
            Matcher m = p("\\b(pediatre|gynecologue|chirurgien\\w*|cardiologue|dentiste|generaliste|ophtalmologue|orl|dermatologue|radiologue)\\b").matcher(plat);
            if (m.find()) s.valeurs.put("specialite", Saisies.capitaliser(m.group(1)));
        }
        Set<String> droits = new TreeSet<>(Optional.ofNullable(s.<Set<String>>valeur("droits")).orElse(Set.of()));
        Matcher enPlus = EN_PLUS.matcher(plat);
        if (enPlus.find()) {
            String suite = plat.substring(enPlus.start());
            for (var d : DROITS.entrySet()) if (d.getKey().matcher(suite).find()) {
                droits.addAll(d.getValue());
                if (d.getValue().contains("DEPENSES.VALIDER")) break;
            }
        }
        if (!droits.isEmpty()) s.valeurs.put("droits", droits);
    }

    /** Le rôle se lit avant « qui peut aussi … » : « caissier qui peut aussi voir le labo » reste un caissier. */
    private static String avantDroitsEnPlus(String plat) {
        Matcher m = EN_PLUS.matcher(plat);
        return m.find() ? plat.substring(0, m.start()) : plat;
    }

    /** « prénom : Awa, nom : Traoré » ou « nom Traoré prénom Awa ». */
    private static String[] nomEtiquete(String texte) {
        Matcher pr = PRENOM_ETIQUETTE.matcher(texte), no = NOM_ETIQUETTE.matcher(texte);
        if (!pr.find() || !no.find()) return null;
        String prenom = pr.group(1), nom = no.group(1);
        if (PAS_UN_NOM.contains(TexteNormalise.plat(prenom)) || PAS_UN_NOM.contains(TexteNormalise.plat(nom))) return null;
        return new String[]{Saisies.capitaliser(prenom), nom.toUpperCase(Locale.ROOT)};
    }

    private static String[] nomApresMarque(String texte) {
        Matcher m = MARQUE_NOM.matcher(texte);
        while (m.find()) {
            String[] nom = nom(texte.substring(m.end()));
            if (nom != null) return nom;
        }
        // « Awa Traoré, caissière » : deux mots en majuscule en tête de phrase.
        Matcher majuscules = Pattern.compile("(?u)\\b(\\p{Lu}[\\p{L}'’\\-]+\\s+\\p{Lu}[\\p{L}'’\\-]+(?:\\s+\\p{Lu}[\\p{L}'’\\-]+)?)").matcher(texte);
        while (majuscules.find()) {
            String[] nom = nom(majuscules.group(1));
            if (nom != null) return nom;
        }
        return null;
    }

    /** Prénom et nom en tête du texte. « TRAORE Awa » (nom en capitales d'abord) est remis dans l'ordre prénom, nom. */
    static String[] nom(String texte) {
        List<String> mots = new ArrayList<>();
        for (String mot : texte.strip().split("[\\s,;:.!?()]+")) {
            if (mot.isBlank()) continue;
            String plat = TexteNormalise.plat(mot);
            boolean ignore = PAS_UN_NOM.contains(plat) || plat.contains(" ") || ROLES.stream().anyMatch(r -> r.mots().matcher(plat).matches());
            if (ignore || !MOT_NOM.matcher(mot).matches()) {
                if (!mots.isEmpty()) break;
                if (!ignore) return null;
                continue;
            }
            mots.add(mot);
            if (mots.size() == 4) break;
        }
        if (mots.size() < 2) return null;
        boolean nomDAbord = mots.get(0).length() > 1 && mots.get(0).equals(mots.get(0).toUpperCase(Locale.ROOT))
            && !mots.get(1).equals(mots.get(1).toUpperCase(Locale.ROOT));
        if (nomDAbord) {
            String nom = mots.remove(0);
            mots.add(nom);
        }
        String prenom = String.join(" ", mots.subList(0, mots.size() - 1));
        return new String[]{Saisies.capitaliser(prenom), mots.get(mots.size() - 1).toUpperCase(Locale.ROOT)};
    }

    private static String formaterTelephone(String brut) {
        String chiffres = brut.replaceAll("\\D", "");
        return chiffres.replaceAll("(\\d{2})(?=\\d)", "$1 ");
    }

    // ---------- Réponses ----------

    private Reponse confirmation(Session s, Role role) {
        s.etape = Etape.CONFIRMATION;
        s.jeton = Jetons.nouveau();
        Map<String, Object> resume = new LinkedHashMap<>();
        resume.put("nom", s.valeur("prenom") + " " + s.valeur("nom"));
        resume.put("rôle", role.libelle());
        resume.put("ce qu'il pourra faire", role.description());
        Set<String> droits = s.valeur("droits");
        if (droits != null && !droits.isEmpty() && !"ADMIN".equals(role.code())) resume.put("droits en plus", String.join(", ", droits));
        resume.put("sexe", s.valeur("sexe"));
        resume.put("téléphone", Objects.toString(vide(s.valeur("telephone")), "aucun"));
        resume.put("connexion", vide(s.valeur("email")) != null ? "avec l'e-mail " + s.valeur("email") : "avec un identifiant (sans e-mail)");
        resume.put("département", s.valeur("departement") != null ? s.valeur("departement") : s.valeur("nouveauDepartement") + " (nouveau)");
        if ("MEDECIN".equals(role.code())) resume.put("spécialité", specialite(s, role));
        return new Reponse(Etat.CONFIRMATION, intention(), null, "Créer ce compte ? Je vous donnerai ensuite son mot de passe provisoire, "
            + "à changer à la première connexion.", List.of(), s.jeton, resume, null);
    }

    private Reponse choix(Session s, String champ, String question) {
        s.champChoix = champ;
        s.etape = Etape.CHOIX;
        return new Reponse(Etat.CHOIX, intention(), null, question, s.vues(), null, Map.of(), null);
    }

    private static void retenirDepartement(Session s, Departement d) {
        s.valeurs.put("departementId", d.getId());
        s.valeurs.put("departement", d.getNom());
    }

    private static String specialite(Session s, Role role) {
        if (s.valeur("specialite") != null) return s.valeur("specialite");
        return "MEDECIN".equals(role.code()) ? "Médecine générale" : role.libelle();
    }

    private static String vide(String v) { return v == null || v.isBlank() ? null : v; }

    static Role role(String code) {
        return code == null ? null : ROLES.stream().filter(r -> r.code().equals(code)).findFirst().orElse(null);
    }

    private static Role role(String code, String libelle, String description, String mots, String departement, String departementMots, String feminin) {
        return new Role(code, libelle, description, p("\\b(" + mots + ")\\b"), departement, p(departementMots), !feminin.isEmpty());
    }

    private static Pattern p(String regex) { return Pattern.compile(regex); }
}
