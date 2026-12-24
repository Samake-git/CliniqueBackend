package Gestion.Clinique.Samake.Model;

import com.fasterxml.jackson.annotation.JsonIgnoreType;
import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/** Un patient attendu par un médecin, un jour, à une heure. Jamais envoyé tel quel : les écrans reçoivent une vue réduite. */
@Data
@Entity
@JsonIgnoreType
public class RendezVous extends StructureEntity  {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;

    private LocalDate jour;
    private LocalTime heureDebut;
    private LocalTime heureFin;
    /** Voir {@link StatutRendezVous}. */
    private String statut;
    /** Raison de la visite, dite par le patient ou l'accueil. */
    private String description;

    /** Plage de consultation publiée ; vide pour un rendez-vous donné hors planning. */
    @ManyToOne
    @JoinColumn(name = "emplois_du_temps_id")
    private EmploiDuTemps emploiDuTemps;

    @ManyToOne
    @JoinColumn(name = "medecin_id")
    private Utilisateur medecin;

    @ManyToOne
    @JoinColumn(name = "patient_id", nullable = false)
    private Utilisateur patient;

    @Column(name = "motif_annulation", length = 300)
    private String motifAnnulation;
    /** Ticket créé à l'arrivée du patient. */
    @Column(name = "ticket_id")
    private Long ticketId;
    @Column(name = "cree_par_id")
    private Long creeParId;
    @Column(name = "cree_le")
    private Instant creeLe;
    /** Dernier rappel au patient (appel, WhatsApp ou courriel). */
    @Column(name = "rappele_le")
    private Instant rappeleLe;
    @Column(name = "rappele_par", length = 160)
    private String rappelePar;

    public Utilisateur getMedecin() {
        return medecin != null || emploiDuTemps == null ? medecin : emploiDuTemps.getCreateur();
    }
}
