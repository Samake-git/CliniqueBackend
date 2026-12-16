package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Model.Triage;
import Gestion.Clinique.Samake.Model.Triage.Priorite;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import Gestion.Clinique.Samake.Repository.TriageRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

@Service
public class TriageService {
    private final TriageRepository revisions;
    private final TicketRepository tickets;

    public TriageService(TriageRepository revisions, TicketRepository tickets) {
        this.revisions = revisions;
        this.tickets = tickets;
    }

    @Transactional(readOnly = true)
    public Fiche consulter(Long ticketId) {
        Ticket ticket = tickets.findById(ticketId).orElseThrow(this::ticketIntrouvable);
        Patient patient = patientDuTicket(ticket);
        return new Fiche(ticketId, patient.getId(), patient.getPrenom(), patient.getNom(),
                triageClos(ticket),
                revisions.findByTicket_IdOrderByRevisionDesc(ticketId).stream().map(Revision::new).toList());
    }

    @Transactional
    public Revision enregistrer(Long ticketId, Demande demande, Long auteurId, boolean correction) {
        Ticket ticket = tickets.findForUpdateById(ticketId).orElseThrow(this::ticketIntrouvable);
        patientDuTicket(ticket);
        if (triageClos(ticket)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Le ticket est clôturé.");
        }
        var precedente = revisions.findFirstByTicket_IdOrderByRevisionDesc(ticketId);
        int revision = 1;
        if (correction) {
            if (precedente.isEmpty() || demande.revision() == null || precedente.get().getRevision() != demande.revision()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La fiche a changé. Rechargez-la.");
            }
            revision = precedente.get().getRevision() + 1;
        } else if (precedente.isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Une fiche de triage existe déjà.");
        }
        valider(demande, correction);
        Triage saisie = new Triage(ticket, revision, demande.priorite(), demande.temperature(),
                demande.systolique(), demande.diastolique(), demande.pouls(), demande.saturation(),
                nettoyer(demande.observations()), nettoyer(demande.soins()),
                correction ? nettoyer(demande.motifCorrection()) : null, auteurId)
                .avecMesures(demande.poids(), demande.taille(), demande.frequenceRespiratoire(), demande.glycemie());
        return new Revision(revisions.save(saisie));
    }

    private Patient patientDuTicket(Ticket ticket) {
        if (ticket.getPatient() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Associez d’abord un patient au ticket.");
        }
        return ticket.getPatient();
    }

    private ResponseStatusException ticketIntrouvable() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket introuvable.");
    }

    private void valider(Demande demande, boolean correction) {
        if (demande.priorite() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sélectionnez la priorité.");
        }
        if ((demande.systolique() == null) != (demande.diastolique() == null)
                || !positif(demande.systolique()) || !positif(demande.diastolique()) || !positif(demande.pouls())
                || demande.temperature() != null && (!Double.isFinite(demande.temperature()) || demande.temperature() <= 0)
                || demande.saturation() != null && (demande.saturation() < 0 || demande.saturation() > 100)
                || demande.poids() != null && (!Double.isFinite(demande.poids()) || demande.poids() <= 0 || demande.poids() > 400)
                || demande.taille() != null && (demande.taille() < 20 || demande.taille() > 260)
                || demande.frequenceRespiratoire() != null && (demande.frequenceRespiratoire() <= 0 || demande.frequenceRespiratoire() > 120)
                || demande.glycemie() != null && (!Double.isFinite(demande.glycemie()) || demande.glycemie() <= 0 || demande.glycemie() > 10)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs et les unités saisies.");
        }
        if (!longueurValide(demande.observations(), 2000) || !longueurValide(demande.soins(), 2000)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Limitez chaque note à 2 000 caractères.");
        }
        if (correction && (demande.motifCorrection() == null || demande.motifCorrection().isBlank()
                || !longueurValide(demande.motifCorrection(), 500))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indiquez le motif de la correction.");
        }
    }

    private boolean positif(Integer valeur) {
        return valeur == null || valeur > 0;
    }

    private boolean longueurValide(String texte, int maximum) {
        return texte == null || texte.strip().length() <= maximum;
    }

    private String nettoyer(String texte) {
        return texte == null || texte.isBlank() ? null : texte.strip();
    }

    public record Demande(Priorite priorite, Double temperature, Integer systolique, Integer diastolique,
                          Integer pouls, Integer saturation, String observations, String soins,
                          String motifCorrection, Integer revision,
                          Double poids, Integer taille, Integer frequenceRespiratoire, Double glycemie) {}

    public record Fiche(Long ticketId, Long patientId, String prenom, String nom, boolean cloture, List<Revision> revisions) {}

    public record Revision(int revision, Priorite priorite, Double temperature, Integer systolique,
                           Integer diastolique, Integer pouls, Integer saturation, String observations,
                           String soins, String motifCorrection, Instant dateSaisie, Long auteurId,
                           Double poids, Integer taille, Integer frequenceRespiratoire, Double glycemie, Double imc,
                           String source) {
        public Revision(Triage saisie) {
            this(saisie.getRevision(), saisie.getPriorite(), saisie.getTemperature(), saisie.getSystolique(),
                    saisie.getDiastolique(), saisie.getPouls(), saisie.getSaturation(), saisie.getObservations(),
                    saisie.getSoins(), saisie.getMotifCorrection(), saisie.getDateSaisie(), saisie.getAuteurId(),
                    saisie.getPoids(), saisie.getTaille(), saisie.getFrequenceRespiratoire(), saisie.getGlycemie(),
                    saisie.getImc(), "TRIAGE");
        }
    }

    /** Les constantes se figent dès que la consultation commence (ticket en consultation ou traité). */
    private static boolean triageClos(Ticket ticket) {
        return Gestion.Clinique.Samake.Model.EtatTicket.TRAITE.equals(ticket.getEtat())
                || Gestion.Clinique.Samake.Model.EtatTicket.EN_CONSULTATION.equals(ticket.getEtat());
    }
}
