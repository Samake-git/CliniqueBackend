package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.DTO.PatientAccueil;
import Gestion.Clinique.Samake.DTO.TicketRequest;
import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Paiement;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.MotifConsultationRepository;
import Gestion.Clinique.Samake.Repository.ConsultationRepository;
import Gestion.Clinique.Samake.Repository.FactureRepository;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.PaiementRepository;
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
    private TicketRepository ticketRepository;

    @Autowired
    private PaiementRepository paiementRepository;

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

    public List<PatientAccueil> rechercherPatients(String recherche) {
        String terme = recherche.strip().toLowerCase(Locale.ROOT);
        if (terme.length() < 2) return List.of();
        if (terme.length() > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Recherche trop longue.");
        return patientRepository.rechercherPourAccueil(terme, PageRequest.of(0, 12));
    }

    // Méthode pour récupérer l'utilisateur connecté
    private Utilisateur getUtilisateurConnecte() throws Exception {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return utilisateurRepository.findByEmail(username)
                .orElseThrow(() -> new Exception("Utilisateur non trouvé"));
    }

    public List<Ticket> getAllTickets() {
        return ticketRepository.findAll();
    }

    public Ticket getTicketById(Long id) {
        return ticketRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Ticket non trouvé"));
    }

    private Ticket getTicketForUpdate(Long id) {
        return ticketRepository.findForUpdateById(id)
                .orElseThrow(() -> new RuntimeException("Ticket non trouvé"));
    }

    @Transactional
    public Ticket ajouterTicket(TicketRequest demande) throws Exception {
        Ticket ticket = new Ticket();
        appliquerInformations(ticket, demande);
        // Récupérer l'utilisateur connecté
        Utilisateur utilisateur = getUtilisateurConnecte(); // Utiliser la méthode déjà décrite

        // Assigner l'utilisateur authentifié au ticket
        ticket.setId(null);
        ticket.setUser(utilisateur);
        ticket.setMedecin(null);
        ticket.setDateCreation(new Date());
        ticket.setEtat("En Attente");
        ticket.setEstPaye(false);
        ticket.setDatePaiement(null);

        if (ticket.getMotifConsultation() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le motif de consultation est requis.");
        }

        // Sauvegarder le ticket dans le repository
        return ticketRepository.save(ticket);
    }


    @Transactional
    public Ticket prendreEnChargeTicket(Long id) throws Exception {
        Ticket ticket = getTicketForUpdate(id);
        if (ticket.getPatient() != null && "Traiter".equals(ticket.getEtat())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce ticket a déjà été traité.");
        }
        Utilisateur medecin = getUtilisateurConnecte();  // Récupérer le médecin connecté

        ticket.setMedecin(medecin);  // Assigner le médecin au ticket
        ticket.setEtat("En cours");
        return ticketRepository.save(ticket);
    }

    @Transactional
    public Ticket traiterTicket(Long id) throws Exception {
        Ticket ticket = getTicketForUpdate(id);
        if (ticket.getPatient() != null && !"Traiter".equals(ticket.getEtat())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Enregistrez la consultation pour terminer ce ticket.");
        }
        if (ticket.getPatient() != null) return ticket;
        Utilisateur medecin = getUtilisateurConnecte();  // Récupérer le médecin connecté

        ticket.setMedecin(medecin);  // Assigner le médecin au ticket
        ticket.setEtat("Traiter");
        return ticketRepository.save(ticket);
    }

    @Transactional
    public Ticket modifierTicket(Long id, TicketRequest ticketDetails) {
        Ticket ticket = getTicketForUpdate(id);
        appliquerInformations(ticket, ticketDetails);
        if (ticket.getPatient() == null && ticketDetails.etat() != null) {
            ticket.setEtat(ticketDetails.etat());
        }
        return ticketRepository.save(ticket);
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
    }

    public long getTicketsEnAttente() {
        return ticketRepository.countByEtat("En Attente");
    }

    public long getTicketsEnCours() {
        return ticketRepository.countByEtat("En cours");
    }

    public long getTicketsTraites() {
        return ticketRepository.countByEtat("Traiter");
    }

    public long getTotalTickets() {
        return ticketRepository.count();
    }

    public Map<String, Long> getTicketsByCreationDate() {
        List<Ticket> tickets = ticketRepository.findAll();
        Map<String, Long> ticketsByCreationDate = new HashMap<>();

        for (Ticket ticket : tickets) {
            String creationDate = new SimpleDateFormat("yyyy-MM-dd").format(ticket.getDateCreation());
            if (ticketsByCreationDate.containsKey(creationDate)) {
                ticketsByCreationDate.put(creationDate, ticketsByCreationDate.get(creationDate) + 1);
            } else {
                ticketsByCreationDate.put(creationDate, 1L);
            }
        }

        return ticketsByCreationDate;
    }


    // Méthode pour payer un ticket

    @Transactional
    public String payerTicket(Long ticketId) throws Exception {
        Utilisateur utilisateur = getUtilisateurConnecte();
        Optional<Ticket> ticketOptional = ticketRepository.findForUpdateById(ticketId);

        if (ticketOptional.isPresent()) {
            Ticket ticket = ticketOptional.get();

            if (factureRepository.existsByTicket_Id(ticketId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Encaissez ce ticket depuis sa facture.");
            }
            if (!ticket.isEstPaye()) {
                double montantAPayer = ticket.getMotifConsultation().getPrix();

                Paiement paiement = new Paiement();
                paiement.setTicket(ticket);
                paiement.setUtilisateur(utilisateur);
                paiement.setMontant((float) montantAPayer);
                paiement.setDatePaiement(new Date());
                paiement.setEstPaye(true);
                paiementRepository.save(paiement);
                ticket.setEstPaye(true);
                ticket.setDatePaiement(new Date());
                ticketRepository.save(ticket);

                return "Le paiement du ticket a été effectué avec succès. Montant : " + montantAPayer;
            } else {
                return "Ce ticket a déjà été payé.";
            }
        } else {
            return "Ticket introuvable.";
        }
    }
}
