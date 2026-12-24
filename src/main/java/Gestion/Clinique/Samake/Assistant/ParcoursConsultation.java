package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;
import Gestion.Clinique.Samake.DTO.PatientAccueil;
import Gestion.Clinique.Samake.DTO.TicketRequest;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Repository.MotifConsultationRepository;
import Gestion.Clinique.Samake.Service.TicketService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.*;

/**
 * Création d'un ticket de consultation à l'accueil : patient → motif → confirmation → {@link TicketService#ajouterTicket}.
 * Le patient et le motif sont toujours résolus dans la base de la structure courante ; le client ne fournit jamais
 * d'identifiant, il choisit seulement un numéro parmi les propositions gardées sur le serveur.
 */
@Component
@RequiredArgsConstructor
public class ParcoursConsultation implements Parcours {
    static final String PERMISSION = "ACCUEIL.CREATE";
    private static final int PROPOSITIONS_MAX = 8;
    private static final String NOUVEAU = "NOUVEAU_PATIENT", AUTRE = "AUTRE_PATIENT", CREER_MOTIF = "CREER_MOTIF";

    private final TicketService tickets;
    private final MotifConsultationRepository motifs;

    @Override public Intention intention() { return Intention.CREATE_CONSULTATION; }

    @Override public boolean autorise(Contexte u) { return u.peut(ModuleStructure.ACCUEIL, PERMISSION); }

    @Override public boolean sensible() { return true; }

    @Override
    public Reponse avancer(Session s, String texte, Entites e, Contexte u) {
        if (e != null && !e.dates().isEmpty() && e.dates().get(0).isAfter(LocalDate.now(EntityExtractor.BAMAKO)))
            s.valeurs.put("dateFuture", e.dates().get(0).toString());
        // La demande initiale (« consultation pédiatrique pour Awa ») sert encore au motif après le choix du patient.
        if (texte != null && s.valeur("texteDemande") == null) s.valeurs.put("texteDemande", texte);
        if (s.valeur("patientId") == null) {
            Reponse r = resoudrePatient(s, texte, e, u);
            if (r != null) return r;
        }
        if (s.valeur("motifId") == null) {
            Reponse r = resoudreMotif(s, texte != null ? texte + " " + s.valeur("texteDemande") : s.valeur("texteDemande"), u);
            if (r != null) return r;
        }
        return confirmation(s);
    }

    @Override
    public Reponse choisir(Session s, Option choisie, Contexte u) {
        if ("patient".equals(s.champChoix) && choisie.valeur() instanceof PatientAccueil p) {
            retenirPatient(s, p);
        } else if (NOUVEAU.equals(choisie.valeur())) {
            // Patient absent de la base : on l'enregistre d'abord, puis le ticket reprend tout seul.
            s.bascule = Intention.CREATE_PATIENT;
            s.valeursBascule.put("puisTicket", true);
            if (s.valeur("nomPropose") != null) s.valeursBascule.put("nomComplet", s.valeur("nomPropose"));
            if (s.valeur("texteDemande") != null) s.valeursBascule.put("texteDemande", s.valeur("texteDemande"));
            return null;
        } else if (AUTRE.equals(choisie.valeur())) {
            s.champChoix = null;
            s.options = List.of();
            s.etape = Etape.COLLECTE;
            s.valeurs.put("attentePatient", true);
            s.attente = "patient";
            return Reponse.simple(Etat.QUESTION, intention(), "Donnez le nom, le numéro de dossier (KY-…) ou le téléphone du patient.");
        } else if (CREER_MOTIF.equals(choisie.valeur())) {
            s.bascule = Intention.CREATE_MOTIF;
            s.valeursBascule.put("puisTicket", true);
            for (String cle : List.of("patientId", "patientLibelle", "telephone", "texteDemande"))
                if (s.valeur(cle) != null) s.valeursBascule.put(cle, s.valeur(cle));
            return null;
        } else if ("motif".equals(s.champChoix)) {
            retenirMotif(s, (MotifConsultation) choisie.valeur());
        }
        s.champChoix = null;
        s.options = List.of();
        s.etape = Etape.COLLECTE;
        return avancer(s, null, null, u);
    }

    @Override
    public Reponse executer(Session s, Contexte u) {
        MotifConsultation motif = new MotifConsultation();
        motif.setId(s.<Integer>valeur("motifId"));
        try {
            Ticket ticket = tickets.ajouterTicket(new TicketRequest("Créé avec l'assistant", s.valeur("telephone"), motif,
                s.valeur("patientId"), null));
            Map<String, Object> resultat = new LinkedHashMap<>();
            resultat.put("ticketId", ticket.getId());
            resultat.put("ticketNumero", ticket.getNumero());
            resultat.put("patient", s.valeur("patientLibelle"));
            resultat.put("motif", s.valeur("motifLibelle"));
            return new Reponse(Etat.TERMINE, intention(), null,
                "Ticket n° " + ticket.getNumero() + " créé pour " + s.valeur("patientLibelle") + ". Le patient peut passer à la caisse.",
                List.of(), null, resultat, "/caisse/" + ticket.getId());
        } catch (Exception ex) {
            throw new IllegalStateException("La création du ticket a échoué.", ex);
        }
    }

    private Reponse resoudrePatient(Session s, String texte, Entites e, Contexte u) {
        String terme = e == null ? null : e.numeroDossier() != null ? e.numeroDossier() : e.telephone() != null ? e.telephone() : e.nomPersonne();
        // Réponse directe à « Pour quel patient ? » : les premiers mots qui ressemblent à un nom servent de recherche
        // (« Adama Samaké, il n'est pas encore enregistré » → « Adama Samaké »).
        if (terme == null && texte != null && Boolean.TRUE.equals(s.valeur("attentePatient")) && e != null && !e.suspect())
            terme = Saisies.nomLibre(texte);
        boolean nouveauAnnonce = texte != null && TexteNormalise.plat(texte)
            .matches(".*\\b(pas (encore )?(enregistr|inscri)\\w*|nouveau patient|nouvelle patiente|premiere (fois|visite))\\b.*");
        if (terme == null) {
            s.valeurs.put("attentePatient", true);
            s.attente = "patient";
            return Reponse.simple(Etat.QUESTION, intention(),
                "Pour quel patient ? Donnez son nom, son numéro de dossier (KY-…) ou son téléphone.");
        }
        List<PatientAccueil> trouves = tickets.rechercherPatients(terme);
        boolean peutEnregistrer = u.peut(null, ParcoursPatient.PERMISSION);
        boolean ressembleAUnNom = terme.matches("[\\p{L}][\\p{L}' \\-]{1,59}") && terme.contains(" ");
        if (trouves.isEmpty() || (nouveauAnnonce && trouves.size() <= PROPOSITIONS_MAX)) {
            s.valeurs.put("attentePatient", true);
            if (ressembleAUnNom) s.valeurs.put("nomPropose", Saisies.capitaliser(terme));
            List<Option> options = new ArrayList<>();
            trouves.forEach(p -> options.add(new Option(libelle(p), p)));
            if (peutEnregistrer) options.add(new Option(ressembleAUnNom
                ? "Enregistrer « " + Saisies.capitaliser(terme) + " » comme nouveau patient" : "Enregistrer un nouveau patient", NOUVEAU));
            options.add(new Option("Chercher un autre nom", AUTRE));
            s.options = options;
            s.champChoix = "patient";
            s.etape = Etape.CHOIX;
            String debut = trouves.isEmpty() ? "Je ne trouve aucun patient pour « " + terme + " »."
                : "Voici les patients déjà enregistrés à ce nom. Est-ce l'un d'eux ?";
            String fin = peutEnregistrer ? " Voulez-vous l'enregistrer maintenant ?" : " Votre compte ne permet pas d'enregistrer un patient.";
            return new Reponse(Etat.CHOIX, intention(), null, debut + (trouves.isEmpty() ? fin : ""), s.vues(), null, Map.of(), null);
        }
        if (trouves.size() == 1) { retenirPatient(s, trouves.get(0)); return null; }
        if (trouves.size() > PROPOSITIONS_MAX) {
            s.valeurs.put("attentePatient", true);
            return Reponse.simple(Etat.QUESTION, intention(),
                "Plusieurs patients correspondent. Précisez avec le numéro de dossier ou le téléphone.");
        }
        List<Option> options = new ArrayList<>(trouves.stream().map(p -> new Option(libelle(p), p)).toList());
        if (peutEnregistrer) options.add(new Option("Aucun : c'est un nouveau patient", NOUVEAU));
        if (ressembleAUnNom) s.valeurs.put("nomPropose", Saisies.capitaliser(terme));
        s.options = options;
        s.champChoix = "patient";
        s.etape = Etape.CHOIX;
        return new Reponse(Etat.CHOIX, intention(), null, "Plusieurs patients correspondent. Lequel ?", s.vues(), null, Map.of(), null);
    }

    private Reponse resoudreMotif(Session s, String texte, Contexte u) {
        List<MotifConsultation> liste = motifs.findAll();
        if (liste.isEmpty()) {
            if (u.peut(ModuleStructure.ACCUEIL, ParcoursMotif.PERMISSION)) {
                s.options = List.of(new Option("Créer un motif de consultation maintenant", CREER_MOTIF));
                s.champChoix = "motif";
                s.etape = Etape.CHOIX;
                return new Reponse(Etat.CHOIX, intention(), null,
                    "Aucun motif de consultation (tarif) n'existe encore dans la structure. Il en faut au moins un pour créer un ticket.",
                    s.vues(), null, Map.of(), null);
            }
            return new Reponse(Etat.REFUSE, intention(), null,
                "Aucun motif de consultation n'est défini dans la structure : un administrateur doit d'abord créer les tarifs.",
                List.of(), null, Map.of(), "/motifconsultation");
        }
        if (liste.size() == 1) { retenirMotif(s, liste.get(0)); return null; }
        if (texte != null) {
            Set<String> mots = new HashSet<>(TexteNormalise.mots(texte));
            List<MotifConsultation> complets = liste.stream().filter(m -> {
                List<String> motsMotif = TexteNormalise.mots(m.getNom()).stream().filter(w -> !w.startsWith("consult")).toList();
                return !motsMotif.isEmpty() && mots.containsAll(motsMotif);
            }).toList();
            if (complets.size() == 1) { retenirMotif(s, complets.get(0)); return null; }
        }
        List<MotifConsultation> tries = liste.stream().sorted(Comparator.comparing(MotifConsultation::getNom, String.CASE_INSENSITIVE_ORDER))
            .limit(12).toList();
        s.options = tries.stream().map(m -> new Option(m.getNom() + " — " + Math.round(m.getPrix()) + " FCFA", m)).toList();
        s.champChoix = "motif";
        s.etape = Etape.CHOIX;
        return new Reponse(Etat.CHOIX, intention(), null, "Quel est le motif de la consultation ?", s.vues(), null, Map.of(), null);
    }

    private Reponse confirmation(Session s) {
        s.etape = Etape.CONFIRMATION;
        s.jeton = Jetons.nouveau();
        Map<String, Object> resume = new LinkedHashMap<>();
        resume.put("patient", s.valeur("patientLibelle"));
        resume.put("motif", s.valeur("motifLibelle"));
        resume.put("prix", s.valeur("motifPrix"));
        String message = "Créer un ticket de consultation pour " + s.valeur("patientLibelle") + ", motif « " + s.valeur("motifLibelle")
            + " » (" + s.valeur("motifPrix") + " FCFA) ?";
        if (s.valeur("dateFuture") != null)
            message += " Attention : le ticket est créé pour aujourd'hui. Pour le " + s.valeur("dateFuture") + ", prenez plutôt un rendez-vous.";
        return new Reponse(Etat.CONFIRMATION, intention(), null, message, List.of(), s.jeton, resume, null);
    }

    private static void retenirPatient(Session s, PatientAccueil p) {
        s.valeurs.put("patientId", p.id());
        s.valeurs.put("patientLibelle", libelle(p));
        if (p.phone() != null) s.valeurs.put("telephone", p.phone());
        s.valeurs.remove("attentePatient");
        s.valeurs.remove("nomPropose");
        s.attente = null;
    }

    private static void retenirMotif(Session s, MotifConsultation m) {
        s.valeurs.put("motifId", m.getId());
        s.valeurs.put("motifLibelle", m.getNom());
        s.valeurs.put("motifPrix", Math.round(m.getPrix()));
    }

    static String libelle(PatientAccueil p) {
        StringBuilder b = new StringBuilder();
        if (p.prenom() != null) b.append(p.prenom()).append(' ');
        if (p.nom() != null) b.append(p.nom());
        if (p.numeroDossier() != null) b.append(" · ").append(p.numeroDossier());
        if (p.age() != null) b.append(" · ").append(p.age()).append(" ans");
        return b.toString().strip();
    }
}
