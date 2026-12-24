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

    @Autowired
    private Gestion.Clinique.Samake.HorsLigne.VisiteSeparee visites;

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
            visites.verrouiller(patientId);
            List<Long> ouvertes = ticketRepository.visitesOuvertes(patientId,
                    Date.from(Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant().minus(java.time.Duration.ofHours(24))),
                    Gestion.Clinique.Samake.HorsLigne.VisiteSeparee.finDeVisite());
            // Faite pendant une coupure, elle est gardée même si un confrère a pris ce ticket entre-temps : elle reste alors sans ticket.
            if (ouvertes.size() == 1 && !(Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.rejouee() && prisParUnAutre(ouvertes.get(0), utilisateur)))
                ticketId = ouvertes.get(0);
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
        consultation.setDateCreation(Date.from(Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant()));

        if (ticket != null) {
            if (ticket.getMedecin() == null || Gestion.Clinique.Samake.Model.EtatTicket.enAttente(ticket.getEtat())) {
                ticket.setMedecin(utilisateur);
                ticket.setPrisEnChargeLe(Date.from(Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant()));
            }
            ticket.setEtat(Gestion.Clinique.Samake.Model.EtatTicket.EN_CONSULTATION);
        }
        Consultation enregistree = consultationRepository.save(consultation);
        if (ticket != null) journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.TICKET, ticket.getId(), "CONSULTATION", "Consultation démarrée (nº " + enregistree.getNumero() + ")");
        return enregistree;
    }



    private boolean prisParUnAutre(Long ticketId, Utilisateur moi) {
        return ticketRepository.findForUpdateById(ticketId).filter(t -> t.getMedecin() != null && !t.getMedecin().getId().equals(moi.getId())
                && !Gestion.Clinique.Samake.Model.EtatTicket.enAttente(t.getEtat())).isPresent();
    }

    // Modifier une consultation existante
    public Consultation modifierConsultation(int id, Consultation updatedConsultation) throws Exception {
        Consultation ConsultationRequest = consultationRepository.findById(id)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Consultation introuvable."));

        // Mettre à jour les champs modifiables uniquement
        ConsultationRequest.setDescription(updatedConsultation.getDescription());
        ConsultationRequest.setNote(updatedConsultation.getNote());

        return consultationRepository.save(ConsultationRequest);
    }

    // Supprimer une consultation
    public void supprimerConsultation(int id) throws Exception {
        Consultation consultation = consultationRepository.findById(id)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Consultation introuvable."));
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
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Consultation introuvable."));
    }


    public List<Consultation> getConsultationsByPatient() throws Exception {
        // Récupérer l'utilisateur connecté
        Utilisateur utilisateur = getUtilisateurConnecte();

        // Vérifier si l'utilisateur est un patient
        if (!(utilisateur instanceof Patient)) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "Réservé au patient connecté.");
        }

        // Récupérer le patient
        Patient patient = (Patient) utilisateur;

        // Récupérer les consultations associées au patient
        List<Consultation> consultations = consultationRepository.findByPatient(patient);

        return consultations;
    }


}
