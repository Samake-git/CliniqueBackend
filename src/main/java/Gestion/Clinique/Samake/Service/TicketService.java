package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.DTO.PatientAccueil;
import Gestion.Clinique.Samake.DTO.TicketRequest;
import Gestion.Clinique.Samake.Model.EtatTicket;
import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.MotifConsultationRepository;
import Gestion.Clinique.Samake.Repository.ConsultationRepository;
import Gestion.Clinique.Samake.Repository.FactureRepository;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import Gestion.Clinique.Samake.Repository.TriageRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.SimpleDateFormat;
import java.util.*;

@Service
public class TicketService {

    @Autowired
    private Gestion.Clinique.Samake.Journal.JournalService journal;

    @Autowired
    private TicketRepository ticketRepository;

    @Autowired
    private MotifConsultationRepository motifConsultationRepository;

    @Autowired
    private UtilisateurRepository utilisateurRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private ConsultationRepository consultationRepository;

    @Autowired
    private TriageRepository triageRepository;

    @Autowired
    private FactureRepository factureRepository;

    @Autowired
    private Gestion.Clinique.Samake.Assistant.InscriptionPatient inscription;

    @Autowired
    private Gestion.Clinique.Samake.Personnel.MedecinsService medecins;

    @Autowired
    private Gestion.Clinique.Samake.HorsLigne.VisiteSeparee visites;

    public List<PatientAccueil> rechercherPatients(String recherche) {
        String terme = recherche.strip().toLowerCase(Locale.ROOT);
        if (terme.length() < 2) return List.of();
        if (terme.length() > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Recherche trop longue.");
        return patientRepository.rechercherPourAccueil(terme, PageRequest.of(0, 12));
    }

    /** Patients les plus récents d'abord, 20 000 au plus : de quoi retrouver un patient à l'accueil pendant une coupure. */
    public List<PatientAccueil> repertoireAccueil() {
        return patientRepository.repertoireAccueil(PageRequest.of(0, 20_000));
    }

    // Méthode pour récupérer l'utilisateur connecté
    private Utilisateur getUtilisateurConnecte() throws Exception {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return utilisateurRepository.findByEmail(username)
                .orElseThrow(() -> new Exception("Utilisateur non trouvé"));
    }

    /** Les 500 tickets les plus récents : une clinique ancienne en a des dizaines de milliers (la liste complète se lit page par page). */
    public List<Ticket> getAllTickets() {
        return ticketRepository.findAll(PageRequest.of(0, 500, org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "id"))).getContent();
    }

    public Ticket getTicketById(Long id) {
        return ticketRepository.findById(id)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Ticket introuvable."));
    }

    private Ticket getTicketForUpdate(Long id) {
        return ticketRepository.findForUpdateById(id)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Ticket introuvable."));
    }

    /**
     * Inscription rapide : le patient est créé avec son nom (ou « Patient à compléter ») et son téléphone, puis le ticket
     * part aussitôt vers la caisse. Le reste de la fiche se complète plus tard.
     */
    @Transactional
    public Ticket ajouterTicketRapide(Gestion.Clinique.Samake.DTO.TicketRapideRequest demande) throws Exception {
        if (demande == null || demande.motifConsultationId() == null || demande.motifConsultationId() <= 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez le motif de consultation.");
        String tel = telephone(demande.tel());
        String description = demande.description() == null ? "" : demande.description().strip();
        if (description.length() > 255) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Description trop longue (255 caractères au plus).");
        MotifConsultation motif = motifConsultationRepository.findById(demande.motifConsultationId().intValue())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Motif de consultation introuvable."));
        String[] nom = separerNom(demande.nomComplet());
        Patient patient = inscription.inscrireRapide(nom[0], nom[1], tel);
        return ajouterTicket(new TicketRequest(description, tel, motif, patient.getId(), null, demande.medecinId()));
    }

    /** Nouveau patient reçu par un soignant pendant une coupure : sa fiche seule. Le ticket reste l'affaire de l'accueil. */
    @Transactional
    public PatientAccueil inscrireRapide(Gestion.Clinique.Samake.DTO.PatientRapideRequest demande) {
        String tel = telephone(demande == null ? null : demande.tel());
        String[] nom = separerNom(demande.nomComplet());
        if (nom[0].isBlank() || nom[1].startsWith("À COMPLÉTER"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indiquez le prénom et le nom du patient.");
        return PatientAccueil.de(inscription.inscrireRapide(nom[0], nom[1], tel), tel);
    }

    private static String telephone(String saisi) {
        String tel = saisi == null ? "" : saisi.strip();
        if (tel.replaceAll("\\D", "").length() < 6 || tel.length() > 30)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indiquez le numéro de téléphone du patient.");
        return tel;
    }

    /** « Awa Diarra » → prénom Awa, nom DIARRA ; « DIARRA Awa » → idem ; vide → « Patient » « À COMPLÉTER ». */
    static String[] separerNom(String complet) {
        String t = complet == null ? "" : complet.strip().replaceAll("\\s+", " ");
        if (t.length() > 120) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nom trop long.");
        if (t.isEmpty()) return new String[]{"Patient", "À COMPLÉTER"};
        String[] mots = t.split(" ");
        if (mots.length == 1) return new String[]{"", mots[0].toUpperCase(java.util.Locale.ROOT)};
        boolean nomDAbord = mots[0].length() > 1 && mots[0].equals(mots[0].toUpperCase(java.util.Locale.ROOT));
        String nom = nomDAbord ? mots[0] : mots[mots.length - 1];
        String prenom = nomDAbord ? String.join(" ", java.util.Arrays.copyOfRange(mots, 1, mots.length))
                : String.join(" ", java.util.Arrays.copyOfRange(mots, 0, mots.length - 1));
        return new String[]{Character.toUpperCase(prenom.charAt(0)) + prenom.substring(1), nom.toUpperCase(java.util.Locale.ROOT)};
    }

    @Transactional
    public Ticket ajouterTicket(TicketRequest demande) throws Exception {
        Ticket ticket = new Ticket();
        appliquerInformations(ticket, demande);
        // Récupérer l'utilisateur connecté
        Utilisateur utilisateur = getUtilisateurConnecte(); // Utiliser la méthode déjà décrite
        Ticket notee = visites.dejaNotee(ticket.getPatient(), ticket.getMotifConsultation(), utilisateur).orElse(null);
        if (notee != null) {
            // Ce que ce poste avait écrit de plus que l'autre n'est pas perdu.
            if (notee.getDescription() == null || notee.getDescription().isBlank()) notee.setDescription(ticket.getDescription());
            if (notee.getMedecinDemande() == null) notee.setMedecinDemande(ticket.getMedecinDemande());
            return notee;
        }

        // Assigner l'utilisateur authentifié au ticket
        ticket.setId(null);
        ticket.setUser(utilisateur);
        ticket.setMedecin(null);
        ticket.setDateCreation(Date.from(Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant()));
        ticket.setEtat("En Attente");
        ticket.setEstPaye(false);
        ticket.setDatePaiement(null);

        if (ticket.getMotifConsultation() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le motif de consultation est requis.");
        }

        // Sauvegarder le ticket dans le repository
        Ticket cree = ticketRepository.save(ticket);
        journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.TICKET, cree.getId(), "CREATION", "Ticket créé · motif : " + cree.getMotifConsultation().getNom()
                + (cree.getPatient() == null ? "" : " · patient : " + cree.getPatient().getPrenom() + " " + cree.getPatient().getNom()));
        if (cree.getPatient() != null)
            journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.PATIENT, cree.getPatient().getId(), "TICKET", "Ticket nº " + cree.getNumero() + " créé (" + cree.getMotifConsultation().getNom() + ")");
        visites.rattacher(cree);
        return cree;
    }


    /**
     * Un seul médecin par ticket : le premier qui le prend le garde (verrou sur la ligne). Un autre reçoit un refus
     * qui dit qui l'a pris ; le même médecin peut recliquer sans effet.
     */
    @Transactional
    public Ticket prendreEnChargeTicket(Long id) throws Exception {
        Ticket ticket = getTicketForUpdate(id);
        Utilisateur moi = getUtilisateurConnecte();
        if (EtatTicket.TRAITE.equals(ticket.getEtat()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce ticket est déjà traité.");
        if (!EtatTicket.enAttente(ticket.getEtat())) {
            if (ticket.getMedecin() != null && ticket.getMedecin().getId().equals(moi.getId())) return ticket;
            throw new ResponseStatusException(HttpStatus.CONFLICT, dejaPris(ticket));
        }
        ticket.setMedecin(moi);
        ticket.setPrisEnChargeLe(new Date());
        ticket.setEtat(EtatTicket.PRIS_EN_CHARGE);
        journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.TICKET, ticket.getId(), "ETAT", "Pris en charge");
        return ticketRepository.save(ticket);
    }

    /**
     * « Patient suivant » : le médecin prend le ticket qui attend depuis le plus longtemps aujourd'hui, parmi ceux qui
     * l'ont demandé et ceux qui n'ont demandé personne. Si un autre médecin le prend au même instant, on passe au suivant.
     */
    @Transactional
    public Ticket prendreSuivant() throws Exception {
        var bamako = java.time.ZoneId.of("Africa/Bamako");
        Date depuis = Date.from(java.time.LocalDate.now(bamako).atStartOfDay(bamako).toInstant());
        for (Long id : ticketRepository.enAttentePour(getUtilisateurConnecte().getId(), EtatTicket.EN_ATTENTE, depuis, org.springframework.data.domain.PageRequest.of(0, 20))) {
            Ticket t = getTicketForUpdate(id);
            if (EtatTicket.enAttente(t.getEtat())) return prendreEnChargeTicket(id);
        }
        long autres = ticketRepository.countByEtatAndPatientIsNotNullAndDateCreationGreaterThanEqual(EtatTicket.EN_ATTENTE, depuis);
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, autres == 0 ? "Aucun patient n'attend pour le moment."
                : "Personne n'attend pour vous. " + autres + (autres > 1 ? " patients attendent" : " patient attend") + " un autre médecin.");
    }

    /** Rendre le ticket à la file (erreur de patient, absence) : par le médecin qui l'a pris ou la direction, avant toute consultation. */
    @Transactional
    public Ticket libererTicket(Long id) throws Exception {
        Ticket ticket = getTicketForUpdate(id);
        Utilisateur moi = getUtilisateurConnecte();
        if (!EtatTicket.PRIS_EN_CHARGE.equals(ticket.getEtat()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, EtatTicket.enAttente(ticket.getEtat())
                    ? "Ce ticket n'est pris en charge par personne." : "La consultation a commencé : le ticket ne peut plus être rendu.");
        verifierTitulaire(ticket, moi);
        ticket.setMedecin(null);
        ticket.setPrisEnChargeLe(null);
        ticket.setEtat(EtatTicket.EN_ATTENTE);
        journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.TICKET, ticket.getId(), "ETAT", "Rendu à la file d'attente");
        return ticketRepository.save(ticket);
    }

    /** Clôture : la consultation doit avoir été enregistrée, et seul le médecin du ticket (ou la direction) le clôt. */
    @Transactional
    public Ticket traiterTicket(Long id) throws Exception {
        Ticket ticket = getTicketForUpdate(id);
        Utilisateur moi = getUtilisateurConnecte();
        if (EtatTicket.TRAITE.equals(ticket.getEtat())) return ticket;
        if (ticket.getPatient() != null) {
            if (!EtatTicket.EN_CONSULTATION.equals(ticket.getEtat()) && !consultationRepository.existsByTicket_Id(id))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Démarrez d'abord la consultation de ce ticket.");
            verifierTitulaire(ticket, moi);
        }
        if (ticket.getMedecin() == null) ticket.setMedecin(moi);
        ticket.setEtat(EtatTicket.TRAITE);
        journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.TICKET, ticket.getId(), "ETAT", "Traité (clôturé)");
        return ticketRepository.save(ticket);
    }

    private static void verifierTitulaire(Ticket ticket, Utilisateur moi) {
        boolean direction = moi.getRoleType() != null && "ADMIN".equals(moi.getRoleType().getNom());
        if (!direction && ticket.getMedecin() != null && !ticket.getMedecin().getId().equals(moi.getId()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, dejaPris(ticket));
    }

    static String dejaPris(Ticket ticket) {
        var p = ticket.getPriseEnCharge();
        String qui = p == null ? "un autre médecin" : "Dr " + p.medecin();
        String quand = p == null || p.le() == null ? "" : " à " + new SimpleDateFormat("HH:mm").format(p.le());
        return "Ticket déjà pris en charge par " + qui + quand + ".";
    }

    @Transactional
    public Ticket modifierTicket(Long id, TicketRequest ticketDetails) {
        Ticket ticket = getTicketForUpdate(id);
        java.util.Map<String, String> avant = ficheTicket(ticket);
        appliquerInformations(ticket, ticketDetails);
        if (ticket.getPatient() == null && ticketDetails.etat() != null) {
            ticket.setEtat(ticketDetails.etat());
        }
        Ticket enregistre = ticketRepository.save(ticket);
        String changements = Gestion.Clinique.Samake.Journal.JournalService.differences(avant, ficheTicket(enregistre));
        if (!changements.isEmpty()) journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.TICKET, id, "MODIFICATION", changements);
        return enregistre;
    }

    private static java.util.Map<String, String> ficheTicket(Ticket t) {
        java.util.Map<String, String> f = new java.util.LinkedHashMap<>();
        f.put("Motif", t.getMotifConsultation() == null ? null : t.getMotifConsultation().getNom());
        f.put("Description", t.getDescription());
        f.put("Téléphone", t.getTel());
        f.put("Patient", t.getPatient() == null ? null : t.getPatient().getPrenom() + " " + t.getPatient().getNom());
        f.put("Médecin demandé", t.getMedecinSouhaite() == null ? null : t.getMedecinSouhaite().nom());
        f.put("État", t.getEtat());
        return f;
    }

    private void appliquerInformations(Ticket ticket, TicketRequest demande) {
        if (demande.patientId() != null) {
            if (ticket.getPatient() == null) {
                Patient patient = patientRepository.findById(demande.patientId())
                        .filter(Patient::isEnabled)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient introuvable."));
                ticket.setPatient(patient);
            } else if (!demande.patientId().equals(ticket.getPatient().getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Le ticket est déjà rattaché à un autre patient.");
            }
        }
        if (demande.description() != null) ticket.setDescription(demande.description());
        if (demande.tel() != null) ticket.setTel(demande.tel());
        if (demande.medecinId() != null) {
            Long actuel = ticket.getMedecinDemande() == null ? 0L : ticket.getMedecinDemande().getId();
            if (!demande.medecinId().equals(actuel))
                ticket.setMedecinDemande(demande.medecinId() == 0 ? null : medecins.choisi(demande.medecinId(), false));
        }
        if (demande.motifConsultation() != null
                && (ticket.getMotifConsultation() == null || demande.motifConsultation().getId() != ticket.getMotifConsultation().getId())) {
            if (ticket.isEstPaye() || (ticket.getId() != null && factureRepository.existsByTicket_Id(ticket.getId()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Le motif d’un ticket facturé ou encaissé ne peut plus être modifié.");
            }
            ticket.setMotifConsultation(motifConsultationRepository.findById(demande.motifConsultation().getId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Motif de consultation introuvable.")));
        }
    }

    @Transactional
    public void supprimerTicket(Long id) {
        Ticket ticket = getTicketForUpdate(id);
        if (consultationRepository.existsByTicket_Id(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce ticket est utilisé par une consultation.");
        }
        if (triageRepository.existsByTicket_Id(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce ticket contient une fiche de triage.");
        }
        if (factureRepository.existsByTicket_Id(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce ticket est rattaché à une facture.");
        }
        ticketRepository.delete(ticket);
        journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.TICKET, id, "SUPPRESSION", "Ticket supprimé"
                + (ticket.getPatient() == null ? "" : " (patient : " + ticket.getPatient().getPrenom() + " " + ticket.getPatient().getNom() + ")"));
    }

    public long getTicketsEnAttente() {
        return ticketRepository.countByEtat(EtatTicket.EN_ATTENTE);
    }

    public long getTicketsEnCours() {
        return ticketRepository.countByEtat(EtatTicket.PRIS_EN_CHARGE) + ticketRepository.countByEtat(EtatTicket.EN_CONSULTATION);
    }

    public long getTicketsTraites() {
        return ticketRepository.countByEtat("Traiter");
    }

    public long getTotalTickets() {
        return ticketRepository.count();
    }

    public Map<String, Long> getTicketsByCreationDate() {
        Map<String, Long> ticketsByCreationDate = new HashMap<>();
        for (Object[] ligne : ticketRepository.compterParJour()) {
            if (ligne[0] != null) ticketsByCreationDate.put(ligne[0].toString(), ((Number) ligne[1]).longValue());
        }
        return ticketsByCreationDate;
    }
}
