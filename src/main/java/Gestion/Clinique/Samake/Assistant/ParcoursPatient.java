package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;
import Gestion.Clinique.Samake.DTO.PatientAccueil;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Service.TicketService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Enregistrement d'un nouveau patient : nom → sexe → âge → téléphone → adresse → confirmation → {@link InscriptionPatient}.
 * Chaque réponse peut donner plusieurs informations à la fois (« Adama Samaké, homme, 34 ans, 76 00 11 22 »).
 * Venu d'une demande de ticket, le parcours reprend ensuite le ticket du patient créé.
 */
@Component
@RequiredArgsConstructor
public class ParcoursPatient implements Parcours {
    static final String PERMISSION = "PATIENTS.CREATE";

    private final InscriptionPatient inscription;
    private final TicketService tickets;

    @Override public Intention intention() { return Intention.CREATE_PATIENT; }

    @Override public boolean autorise(Contexte u) { return u.peut(null, PERMISSION); }

    @Override public boolean sensible() { return true; }

    @Override
    public Reponse avancer(Session s, String texte, Entites e, Contexte u) {
        if (s.valeur("nomComplet") != null) retenirNom(s, (String) s.valeurs.remove("nomComplet"));
        if (texte != null && s.tours <= 1 && s.attente == null && s.valeur("puisTicket") == null
                && TexteNormalise.plat(texte).matches(".*\\b(consult\\w*|ticket)\\b.*")) s.valeurs.put("puisTicket", true);
        if (texte != null && !(e != null && e.suspect())) lire(s, texte, e);
        s.attente = null;
        if (s.valeur("nom") == null) {
            s.attente = "nom";
            return Reponse.simple(Etat.QUESTION, intention(), "Quels sont le prénom et le nom du patient ?");
        }
        if (s.valeur("sexe") == null) {
            s.options = List.of(new Option("Femme", "Femme"), new Option("Homme", "Homme"));
            s.champChoix = "sexe";
            s.etape = Etape.CHOIX;
            return new Reponse(Etat.CHOIX, intention(), null, s.valeur("prenom") + " " + s.valeur("nom") + " est :", s.vues(), null,
                Map.of(), null);
        }
        if (s.valeur("age") == null) {
            s.attente = "age";
            return Reponse.simple(Etat.QUESTION, intention(), "Quel âge a le patient ? (par exemple « 34 ans », ou « 8 mois » pour un bébé)");
        }
        if (s.valeur("telephone") == null && s.valeur("sansTelephone") == null) {
            s.attente = "telephone";
            return Reponse.simple(Etat.QUESTION, intention(), "Son numéro de téléphone ? (écrivez « aucun » s'il n'en a pas)");
        }
        if (s.valeur("adresse") == null) {
            s.attente = "adresse";
            return Reponse.simple(Etat.QUESTION, intention(), "Où habite-t-il ou elle ? (quartier et ville, ou « inconnue »)");
        }
        return confirmation(s);
    }

    @Override
    public Reponse choisir(Session s, Option choisie, Contexte u) {
        if ("sexe".equals(s.champChoix)) s.valeurs.put("sexe", choisie.valeur());
        s.champChoix = null;
        s.options = List.of();
        s.etape = Etape.COLLECTE;
        return avancer(s, null, null, u);
    }

    @Override
    public Reponse executer(Session s, Contexte u) {
        try {
            Patient p = inscription.inscrire(s.valeur("prenom"), s.valeur("nom"), s.valeur("sexe"), s.valeur("age"),
                s.valeur("telephone"), "inconnue".equals(s.valeur("adresse")) ? "" : s.valeur("adresse"));
            String libelle = p.getPrenom() + " " + p.getNom() + " · " + p.getNumeroDossier();
            Map<String, Object> resultat = new LinkedHashMap<>();
            resultat.put("patientId", p.getId());
            resultat.put("dossier", p.getNumeroDossier());
            resultat.put("patient", p.getPrenom() + " " + p.getNom());
            if (Boolean.TRUE.equals(s.valeur("puisTicket"))) {
                s.suite = Intention.CREATE_CONSULTATION;
                s.valeursSuite.put("patientId", p.getId());
                s.valeursSuite.put("patientLibelle", libelle);
                if (p.getPhone() != null && !p.getPhone().isBlank()) s.valeursSuite.put("telephone", p.getPhone());
                if (s.valeur("texteDemande") != null) s.valeursSuite.put("texteDemande", s.valeur("texteDemande"));
            }
            return new Reponse(Etat.TERMINE, intention(), null, "Patient enregistré : " + libelle + ". Son accès à l'application patient "
                + "s'imprime depuis sa fiche (« Patients »).", List.of(), null, resultat, "/dossier/" + p.getId());
        } catch (org.springframework.web.server.ResponseStatusException ex) {
            return Reponse.simple(Etat.REFUSE, intention(), ex.getReason() == null ? "Informations invalides." : ex.getReason());
        } catch (Exception ex) {
            throw new IllegalStateException("L'enregistrement du patient a échoué.", ex);
        }
    }

    /** Prend dans la réponse tout ce qui est reconnaissable, quel que soit le champ demandé. */
    private void lire(Session s, String texte, Entites e) {
        String attente = s.attente;
        if (s.valeur("nom") == null) {
            String nom = e != null && e.nomPersonne() != null ? e.nomPersonne() : null;
            if (nom == null && "nom".equals(attente)) nom = Saisies.nomLibre(texte);
            if (nom == null && attente == null) nom = Saisies.nomLibre(texte, true);
            if (nom != null) retenirNom(s, nom);
        }
        String sexe = Saisies.sexe(texte);
        if (sexe != null && s.valeur("sexe") == null) s.valeurs.put("sexe", sexe);
        Integer age = Saisies.age(texte, "age".equals(attente));
        if (age == null && e != null && !e.dates().isEmpty() && e.dates().get(0).isBefore(java.time.LocalDate.now(EntityExtractor.BAMAKO)))
            age = java.time.Period.between(e.dates().get(0), java.time.LocalDate.now(EntityExtractor.BAMAKO)).getYears();
        if (age != null && s.valeur("age") == null) s.valeurs.put("age", age);
        if (e != null && e.telephone() != null) s.valeurs.put("telephone", e.telephone());
        String plat = TexteNormalise.plat(texte);
        if ("telephone".equals(attente) && plat.matches("(aucun|aucune|non|pas de (telephone|numero)|il n en a pas|elle n en a pas|rien|pas)"))
            s.valeurs.put("sansTelephone", true);
        if ("adresse".equals(attente)) {
            if (plat.matches("(inconnue?|je ne sais pas|je sais pas|nsp|aucune|non|pas)")) s.valeurs.put("adresse", "inconnue");
            else if (texte.length() <= 120 && texte.matches("[\\p{L}0-9'’ ,.\\-/]{2,120}")) s.valeurs.put("adresse", texte.strip());
        }
    }

    static void retenirNom(Session s, String complet) {
        String[] mots = Saisies.capitaliser(complet.strip()).split("\\s+");
        if (mots.length < 2) {
            s.valeurs.put("prenom", mots[0]);
            return; // un seul mot : on redemandera le nom complet
        }
        s.valeurs.put("nom", mots[mots.length - 1]);
        s.valeurs.put("prenom", String.join(" ", Arrays.copyOf(mots, mots.length - 1)));
    }

    private Reponse confirmation(Session s) {
        s.etape = Etape.CONFIRMATION;
        s.jeton = Jetons.nouveau();
        Map<String, Object> resume = new LinkedHashMap<>();
        resume.put("prénom", s.valeur("prenom"));
        resume.put("nom", s.valeur("nom"));
        resume.put("sexe", s.valeur("sexe"));
        resume.put("âge", s.valeur("age") + " ans");
        resume.put("téléphone", s.valeur("telephone") == null ? "aucun" : s.valeur("telephone"));
        resume.put("adresse", s.valeur("adresse"));
        String message = "Enregistrer " + s.valeur("prenom") + " " + s.valeur("nom") + " comme nouveau patient ?";
        List<PatientAccueil> homonymes = tickets.rechercherPatients(s.valeur("prenom") + " " + s.valeur("nom"));
        if (!homonymes.isEmpty())
            message += " Attention : " + homonymes.size() + " patient(s) du même nom existe(nt) déjà ("
                + ParcoursConsultation.libelle(homonymes.get(0)) + "). Vérifiez qu'il ne s'agit pas de la même personne.";
        if (Boolean.TRUE.equals(s.valeur("puisTicket"))) message += " Je créerai ensuite son ticket.";
        return new Reponse(Etat.CONFIRMATION, intention(), null, message, List.of(), s.jeton, resume, null);
    }
}
