package Gestion.Clinique.Samake.Model;


import Gestion.Clinique.Samake.DTO.PatientAccueil;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;
import java.util.Date;



@Data
@Entity
public class Ticket extends StructureEntity  {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Temporal(TemporalType.TIMESTAMP)
    private Date dateCreation; // Date de création automatique

    private String description;
    private String tel;
    private String etat; // "En attente", "Pris en charge", "Traité"
    private boolean estPaye;
    private Date datePaiement;

    @JsonIgnore
    @ManyToOne
    @JoinColumn(name = "patient_id")
    private Patient patient;

    public PatientAccueil getPatientAccueil() {
        return PatientAccueil.de(patient, tel);
    }

    @ManyToOne
    @JoinColumn(name = "motif_consultation_id", nullable = false)
    private MotifConsultation motifConsultation;

    @ManyToOne
    @JoinColumn(name = "created_by_user_id")
    private Utilisateur user; // Créé par le patient


    @ManyToOne
    @JoinColumn(name = "prisencharge_user_id")
    private Utilisateur medecin; // Pris en charge par le médecin


    /** Avancement de la visite pour la file d'accueil : triage saisi, consultation ouverte (non stockés). */
    @Transient
    private Boolean trie;
    @Transient
    private Boolean consulte;

    // Constructeur pour définir la date automatiquement à "now"
    public Ticket() {
        this.dateCreation = new Date(); // Date et heure actuelles
    }

}
