package Gestion.Clinique.Samake.Service;


import Gestion.Clinique.Samake.Model.Consultation;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.ConsultationRepository;
import Gestion.Clinique.Samake.Repository.AnalyseRepository;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.SecurityConfig.Permission;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Date;
import java.util.List;

@Service
public class ConsultationService {

    @Autowired
    private Gestion.Clinique.Samake.Journal.JournalService journal;
    @Autowired
    private UtilisateurRepository utilisateurRepository;

    @Autowired
    private ConsultationRepository consultationRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private TicketRepository ticketRepository;

    @Autowired
    private AnalyseRepository analyses;

    private Utilisateur getUtilisateurConnecte() throws Exception {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        Utilisateur utilisateur = utilisateurRepository.findByEmail(username)
                .orElseThrow(() -> new Exception("Utilisateur non trouvé"));

        return utilisateur;
    }

    @Transactional
    public Consultation ajouterConsultation(Long patientId, Long ticketId, String description, String note) throws Exception {
        Utilisateur utilisateur = getUtilisateurConnecte();
        Ticket ticket = null;
        boolean lectureAccueil = utilisateur.getAuthorities().stream()
                .anyMatch(droit -> Permission.ACCUEIL_READ.code().equals(droit.getAuthority()));
        if (ticketId == null && patientId != null && lectureAccueil) {
            // Le patient a une seule visite ouverte du jour (ticket pris à l'accueil) : la consultation s'y rattache,
            // sinon ses analyses ne pourraient ni être facturées ni être prélevées.
            List<Long> ouvertes = ticketRepository.visitesOuvertes(patientId,
                    Date.from(java.time.Instant.now().minus(java.time.Duration.ofHours(24))));
            if (ouvertes.size() == 1) ticketId = ouvertes.get(0);
        }
        if (ticketId != null) {
            if (!lectureAccueil) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            ticket = ticketRepository.findForUpdateById(ticketId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket introuvable."));
            if (consultationRepository.existsByTicket_Id(ticketId) || Gestion.Clinique.Samake.Model.EtatTicket.TRAITE.equals(ticket.getEtat())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Une consultation existe déjà pour ce ticket.");
            }
            // Un ticket pris en charge appartient à son médecin : un autre ne peut pas le consulter à sa place.
            boolean direction = utilisateur.getRoleType() != null && "ADMIN".equals(utilisateur.getRoleType().getNom());
            if (!direction && ticket.getMedecin() != null && !ticket.getMedecin().getId().equals(utilisateur.getId())
                    && !Gestion.Clinique.Samake.Model.EtatTicket.enAttente(ticket.getEtat())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, TicketService.dejaPris(ticket));
            }
            if (ticket.getPatient() == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Associez d’abord un patient au ticket.");
            }
            Long patientDuTicket = ticket.getPatient().getId();
            if (patientId != null && !patientId.equals(patientDuTicket)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Le patient doit correspondre au ticket.");
            }
            patientId = patientDuTicket;
        }
        if (patientId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sélectionnez un patient.");
        Patient patient = patientRepository.findById(patientId).filter(Patient::isEnabled)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient introuvable."));

        // Créer la consultation et assigner les valeurs
        Consultation consultation = new Consultation();
        consultation.setDescription(description);
        consultation.setNote(note);
        consultation.setMedecin(utilisateur);
        consultation.setPatient(patient);
        consultation.setTicket(ticket);
        consultation.setDateCreation(new Date());

        if (ticket != null) {
            if (ticket.getMedecin() == null || Gestion.Clinique.Samake.Model.EtatTicket.enAttente(ticket.getEtat())) {
                ticket.setMedecin(utilisateur);
                ticket.setPrisEnChargeLe(new Date());
            }
            ticket.setEtat(Gestion.Clinique.Samake.Model.EtatTicket.EN_CONSULTATION);
        }
        Consultation enregistree = consultationRepository.save(consultation);
        if (ticket != null) journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.TICKET, ticket.getId(), "CONSULTATION", "Consultation démarrée (nº " + enregistree.getId() + ")");
        return enregistree;
    }



    // Modifier une consultation existante
    public Consultation modifierConsultation(int id, Consultation updatedConsultation) throws Exception {
        Consultation ConsultationRequest = consultationRepository.findById(id)
                .orElseThrow(() -> new Exception("Consultation non trouvée avec l'ID : " + id));

        // Mettre à jour les champs modifiables uniquement
        ConsultationRequest.setDescription(updatedConsultation.getDescription());
        ConsultationRequest.setNote(updatedConsultation.getNote());

        return consultationRepository.save(ConsultationRequest);
    }

    // Supprimer une consultation
    public void supprimerConsultation(int id) throws Exception {
        Consultation consultation = consultationRepository.findById(id)
                .orElseThrow(() -> new Exception("Consultation non trouvée avec l'ID : " + id));
        if (analyses.existsByConsultation_Id(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette consultation contient des demandes d’analyse.");
        }
        consultationRepository.deleteById(id);
    }

    // Afficher toutes les consultations
    public List<Consultation> getAllConsultations() {
        return consultationRepository.findAll();
    }

    // Afficher une consultation par ID
    public Consultation getConsultationById(int id) throws Exception {
        return consultationRepository.findById(id)
                .orElseThrow(() -> new Exception("Consultation non trouvée avec l'ID : " + id));
    }


    public List<Consultation> getConsultationsByPatient() throws Exception {
        // Récupérer l'utilisateur connecté
        Utilisateur utilisateur = getUtilisateurConnecte();
        System.out.println("Utilisateur connecté : " + utilisateur.getEmail());

        // Vérifier si l'utilisateur est un patient
        if (!(utilisateur instanceof Patient)) {
            throw new Exception("L'utilisateur connecté n'est pas un patient.");
        }

        // Récupérer le patient
        Patient patient = (Patient) utilisateur;

        // Récupérer les consultations associées au patient
        List<Consultation> consultations = consultationRepository.findByPatient(patient);
        System.out.println("Consultations trouvées pour le patient : " + patient.getUsername());

        return consultations;
    }


}
