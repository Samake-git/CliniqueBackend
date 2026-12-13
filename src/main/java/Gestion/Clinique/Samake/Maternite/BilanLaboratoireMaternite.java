package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.Consultation;
import Gestion.Clinique.Samake.Repository.ConsultationRepository;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import Gestion.Clinique.Samake.Service.ConsultationService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;

/**
 * Pont maternité → laboratoire : la sage-femme prescrit le bilan prénatal sans quitter le suivi de grossesse.
 * Le bilan est rattaché à la consultation de la visite du jour (ticket pris à l'accueil), seule façon de le facturer
 * et donc de le prélever.
 */
@Service
public class BilanLaboratoireMaternite {
    private final GrossesseRepository grossesses;
    private final ConsultationRepository consultations;
    private final TicketRepository tickets;
    private final ConsultationService consultationService;

    public BilanLaboratoireMaternite(GrossesseRepository grossesses, ConsultationRepository consultations, TicketRepository tickets,
                                     ConsultationService consultationService) {
        this.grossesses = grossesses;
        this.consultations = consultations;
        this.tickets = tickets;
        this.consultationService = consultationService;
    }

    public record Liaison(int consultationId, Long ticketId, boolean creee) {}

    @Transactional
    public Liaison consultationDuJour(Long grossesseId) {
        Grossesse grossesse = grossesses.findById(grossesseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Grossesse introuvable."));
        Long patientId = grossesse.getPatient().getId();
        Date depuis = Date.from(Instant.now().minus(Duration.ofHours(24)));
        for (Consultation consultation : consultations.findTop20ByPatient_IdOrderByDateCreationDesc(patientId)) {
            if (consultation.getDateCreation() == null || consultation.getDateCreation().before(depuis)) break;
            if (consultation.getTicket() != null) {
                return new Liaison(consultation.getId(), consultation.getTicket().getId(), false);
            }
        }
        List<Long> ouvertes = tickets.visitesOuvertes(patientId, depuis);
        if (ouvertes.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Aucune visite ouverte aujourd’hui pour cette patiente : prenez-lui d’abord un ticket à l’accueil, puis prescrivez le bilan.");
        }
        if (ouvertes.size() > 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Plusieurs visites ouvertes pour cette patiente : ouvrez la consultation depuis l’accueil pour choisir la bonne.");
        }
        try {
            Consultation consultation = consultationService.ajouterConsultation(patientId, ouvertes.get(0),
                    "Maternité", "Bilan prénatal prescrit depuis le suivi de grossesse.");
            return new Liaison(consultation.getId(), ouvertes.get(0), true);
        } catch (ResponseStatusException erreur) {
            throw erreur;
        } catch (Exception erreur) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Consultation impossible à ouvrir.", erreur);
        }
    }
}
